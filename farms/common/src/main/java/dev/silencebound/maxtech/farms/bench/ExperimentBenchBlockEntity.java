package dev.silencebound.maxtech.farms.bench;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.FarmsTasks;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabMachine;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.ExperimentOption;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchData;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.schedule.ScheduledTask;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskPriority;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The experiment bench (Farms PRD 6, FM3 item 3): runs one bench cell at a time for the team of the player who placed
 * it. A player selects a cell, fills the input slots and, when the cell asks for one, the specimen slot; a member of
 * the owner's team presses Start, which takes what the cell uses (the inputs, and the specimen; counts, MU and medium
 * scaled by {@code research.costMultiplier}) and the run begins. Until Start nothing is used, and the slots are
 * ordinary slots. A run draws its MU and medium from the hub of the lab whose tubes touch the bench, step by step
 * ({@link BenchCosts}); without a hub, MU or medium it pauses and keeps its progress, and goes on when they are back.
 * At its end the cell is completed through {@link Research#complete} for the team that started the run, saved on it; a
 * run that cannot complete because the team has the cell already or the cell changed gives back what Start took.
 * <p>
 * Only a cell the owner's team can complete starts: research on, the bench owned, the cell available and not complete.
 * A bench nobody placed (a dispenser, a command) runs nothing while research is on. The owner is the placing player,
 * saved like the vat's and not put on the dropped item; whoever places the item owns it again, while a run carried on
 * the item still completes for the team that started it.
 * <p>
 * Nothing ticks: the run is one task in Farms' group that steps every {@link #STEP} ticks while a run goes on, waits
 * for an event (the lab, its hub or the hub's tank changing, the config) while it lacks them, backs off while it waits
 * for MU (the hub has no MU event), and sleeps with no timer while the bench is idle. The run, the slots and the
 * selection are saved, and travel on the dropped item, so a broken bench loses nothing. Server thread only.
 */
public final class ExperimentBenchBlockEntity extends BlockEntity implements LabMachine {
    /** The input slots, {@code 0} to {@code INPUTS - 1}. */
    public static final int INPUTS = 4;
    /** The specimen slot. */
    public static final int SPECIMEN = INPUTS;
    /** Every slot. */
    public static final int SLOTS = INPUTS + 1;
    /** Ticks between the steps of a run; each step pays its share of the MU and medium. */
    public static final int STEP = 20;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ITEMS = "items";
    /** The placing player's UUID; the key and form the vat uses. */
    private static final String OWNER = "owner";
    private static final String SELECTED = "selected";
    private static final String RUN = "run";
    private static final String RUN_ENTRY = "entry";
    private static final String RUN_OPTION = "option";
    private static final String RUN_DONE = "done";
    private static final String RUN_TEAM = "team";
    private static final String RUN_USED = "used";
    private static final Codec<ExperimentOption> OPTION_CODEC = ExperimentOption.CODEC.codec();

    private final SimpleContainer slots = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            ended = null;
            ExperimentBenchBlockEntity.this.setChanged();
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot != SPECIMEN || isSpecimen(stack);
        }
    };
    private final BenchTask task = new BenchTask();
    /** How many items Start takes from each input slot, worked out by the last {@link #check}. */
    private final int[] take = new int[INPUTS];
    private @Nullable UUID owner;
    private @Nullable ResourceLocation selected;
    private @Nullable Run run;
    /** Why the run waits, or {@link BenchStatus#RUNNING}; not saved, the first step after a load sets it again. */
    private BenchStatus runState = BenchStatus.RUNNING;
    /** Game time of the run's last step, or -1 when the next step only starts the clock (after Start or a pause). */
    private long lastStep = -1;
    /** The lab whose tubes touch the bench; its hub powers runs. */
    private @Nullable LabNetwork lab;
    /** The option {@link #check} found for the selected cell. */
    private @Nullable ExperimentOption checkedOption;
    /** Why the last run ended without its cell, until the slots or the selection change; not saved. */
    private @Nullable BenchStatus ended;
    /** Set while the task runs, so the changes it makes do not wake it again. */
    private boolean working;

    /**
     * The run of one cell: the option as it was at Start (scaled), so its costs stay those the player saw; the team it
     * completes for; and what Start took from each slot, given back when the run ends without its cell.
     */
    private static final class Run {
        final ResourceLocation entry;
        final ExperimentOption option;
        final UUID team;
        final NonNullList<ItemStack> used;
        int done;

        Run(ResourceLocation entry, ExperimentOption option, UUID team, NonNullList<ItemStack> used, int done) {
            this.entry = entry;
            this.option = option;
            this.team = team;
            this.used = used;
            this.done = Math.clamp(done, 0, option.ticks());
        }
    }

    public ExperimentBenchBlockEntity(BlockPos pos, BlockState state) {
        super(FarmsContent.EXPERIMENT_BENCH_ENTITY.get(), pos, state);
    }

    /** Whether {@code stack} may go in the specimen slot. */
    public static boolean isSpecimen(ItemStack stack) {
        return SpecimenItem.data(stack) != null;
    }

    /** The first experiment option of {@code entry}, or null when it is no bench cell. */
    public static @Nullable ExperimentOption experimentOf(ResearchTree.Entry entry) {
        List<ResearchOption> options = entry.entry().anyOf();
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i) instanceof ExperimentOption experiment) {
                return experiment;
            }
        }
        return null;
    }

    /** The input slots and the specimen slot ({@link #SPECIMEN}). */
    public SimpleContainer slots() {
        return slots;
    }

    /** The player whose team the bench runs for, or empty for a bench nobody placed. */
    public Optional<UUID> owner() {
        return Optional.ofNullable(owner);
    }

    /** Sets who owns the bench, the player who placed it, or nobody. */
    public void setOwner(@Nullable UUID value) {
        owner = value;
        setChanged();
        wakeIfWaiting();
    }

    /** The selected cell, or empty. */
    public Optional<ResourceLocation> selected() {
        return Optional.ofNullable(selected);
    }

    /**
     * Selects {@code id}, a bench cell of the loaded tree, or nothing for null; refused (false) during a run, since one
     * experiment runs at a time, and for an id that is no bench cell.
     */
    public boolean select(@Nullable ResourceLocation id) {
        if (run != null) {
            return false;
        }
        if (id != null) {
            ResearchTree tree = tree();
            ResearchTree.Entry entry = tree == null ? null : tree.entry(id).orElse(null);
            if (entry == null || experimentOf(entry) == null) {
                return false;
            }
        }
        selected = id;
        ended = null;
        setChanged();
        return true;
    }

    /** The cell running, or empty while the bench is idle. */
    public Optional<ResourceLocation> running() {
        Run current = run;
        return current == null ? Optional.empty() : Optional.of(current.entry);
    }

    /** Ticks the run has done, 0 while idle. */
    public int progress() {
        Run current = run;
        return current == null ? 0 : current.done;
    }

    /** Ticks the run takes in all, 0 while idle. */
    public int progressTotal() {
        Run current = run;
        return current == null ? 0 : current.option.ticks();
    }

    /** The lab whose tubes touch the bench, or empty. */
    public Optional<LabNetwork> lab() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? Optional.empty() : Optional.of(current);
    }

    /** The hub of the bench's lab, or null without one; allocates nothing, for the menu's data read every tick. */
    public @Nullable LabHubBlockEntity labHub() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? null : current.hubOrNull();
    }

    /** {@code network} found the bench beside its tubes ({@code joined}) or no longer does. Called by the lab only. */
    @Override
    public void setLab(LabNetwork network, boolean joined) {
        if (joined) {
            lab = network;
        } else if (lab == network) {
            lab = null;
        }
        wakeIfWaiting();
    }

    /** The lab's hub, its tank or the config changed: a run that waits for them looks again. Called by the lab. */
    @Override
    public void labChanged() {
        wakeIfWaiting();
    }

    /** The task, for tests that run a step now. */
    @VisibleForTesting
    public ScheduledTask task() {
        return task;
    }

    /** What the status line says: why Start is refused, that it may start, or how the run goes. */
    public BenchStatus status() {
        if (run != null) {
            return runState;
        }
        BenchStatus last = ended;
        return last != null ? last : check();
    }

    /** What the status line says to {@code viewer}: as {@link #status()}, and that they may not press Start. */
    public BenchStatus status(UUID viewer) {
        BenchStatus status = status();
        return status == BenchStatus.READY && !isMember(viewer) ? BenchStatus.NOT_MEMBER : status;
    }

    /** Whether {@code player} is on the owner's team in Farms' tree, so may press Start. */
    public boolean isMember(UUID player) {
        UUID who = owner;
        if (who == null || !(level instanceof ServerLevel server)) {
            return false;
        }
        return Research.team(server.getServer(), FarmsResearch.TREE, player).team()
                .equals(Research.team(server.getServer(), FarmsResearch.TREE, who).team());
    }

    /**
     * Starts the selected cell for {@code player}, a member of the owner's team, when it may start
     * ({@link BenchStatus#READY}): takes the inputs and the specimen the cell uses and returns
     * {@link BenchStatus#RUNNING}; otherwise takes nothing and returns why not.
     */
    public BenchStatus start(UUID player) {
        if (run != null) {
            return runState;
        }
        BenchStatus checked = check();
        ExperimentOption option = checkedOption;
        ResourceLocation id = selected;
        UUID who = owner;
        if (checked != BenchStatus.READY || option == null || id == null || who == null
                || !(level instanceof ServerLevel server)) {
            return checked;
        }
        if (!isMember(player)) {
            return BenchStatus.NOT_MEMBER;
        }
        NonNullList<ItemStack> used = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < INPUTS; i++) {
            if (take[i] > 0) {
                used.set(i, slots.removeItem(i, take[i]));
            }
        }
        if (option.specimen().isPresent()) {
            used.set(SPECIMEN, slots.removeItem(SPECIMEN, 1));
        }
        UUID team = Research.team(server.getServer(), FarmsResearch.TREE, who).team();
        run = new Run(id, option, team, used, 0);
        runState = BenchStatus.RUNNING;
        lastStep = -1;
        setChanged();
        task.wake();
        return BenchStatus.RUNNING;
    }

    /** Whether Start may go now, and why not; sets {@link #take} and {@link #checkedOption} on the way. */
    private BenchStatus check() {
        checkedOption = null;
        ResourceLocation id = selected;
        if (id == null) {
            return BenchStatus.PICK;
        }
        if (!(level instanceof ServerLevel server)) {
            return BenchStatus.PICK;
        }
        if (!FarmsResearch.TREE.active()) {
            return BenchStatus.RESEARCH_OFF;
        }
        UUID who = owner;
        if (who == null) {
            return BenchStatus.NO_OWNER;
        }
        ResearchTree tree = tree();
        ResearchTree.Entry entry = tree == null ? null : tree.entry(id).orElse(null);
        ExperimentOption unscaled = entry == null ? null : experimentOf(entry);
        if (entry == null || unscaled == null) {
            return BenchStatus.NOT_AVAILABLE;
        }
        ExperimentOption option = unscaled.scaled(FarmsServerConfig.researchCostMultiplier());
        ResearchState team = Research.team(server.getServer(), FarmsResearch.TREE, who);
        if (Research.isComplete(team, entry)) {
            return BenchStatus.COMPLETE;
        }
        if (!Research.isAvailable(team, entry)) {
            return BenchStatus.NOT_AVAILABLE;
        }
        if (!BenchInputs.plan(option.inputs(), slots, take)) {
            return BenchStatus.MISSING_INPUTS;
        }
        ExperimentOption.SpecimenNeed need = option.specimen().orElse(null);
        if (need != null) {
            Specimen specimen = SpecimenItem.data(slots.getItem(SPECIMEN));
            if (specimen == null) {
                return BenchStatus.NO_SPECIMEN;
            }
            if (!need.fits(specimen,
                    specimen.kind() == SpecimenKind.MOB ? DangerClasses.of(specimen.target()).orElse(null) : null)) {
                return BenchStatus.WRONG_SPECIMEN;
            }
        }
        checkedOption = option;
        return BenchStatus.READY;
    }

    private @Nullable ResearchTree tree() {
        return level instanceof ServerLevel server
                ? Research.data(server.getServer(), FarmsResearch.TREE).index()
                : null;
    }

    /** Wakes a run that waits for an event; an idle bench and a stepping run stay as they are. */
    private void wakeIfWaiting() {
        if (!working && run != null && runState != BenchStatus.RUNNING) {
            task.wake();
        }
    }

    /** One step of the run, or why it waits; see the class comment. */
    private int step(ServerLevel server, long gameTime) {
        Run current = run;
        if (current == null) {
            lastStep = -1;
            return ScheduledTask.WAIT;
        }
        if (!FarmsResearch.TREE.active()) {
            return pause(BenchStatus.RESEARCH_OFF, ScheduledTask.WAIT);
        }
        int ticks = current.option.ticks();
        if (current.done >= ticks) {
            return finish(server, current);
        }
        LabHubBlockEntity hub = labHub();
        if (hub == null) {
            return pause(BenchStatus.NO_LAB, ScheduledTask.WAIT);
        }
        if (lastStep < 0 || runState != BenchStatus.RUNNING) {
            // The clock starts now: the time before (paused, or before Start) is not paid for or counted.
            if (hub.energy().stored() <= 0 && current.option.mu() > 0) {
                return pause(BenchStatus.NO_POWER, ScheduledTask.IDLE);
            }
            if (current.option.medium() > 0 && hub.storage().tank().amount() <= 0) {
                return pause(BenchStatus.NO_MEDIUM, ScheduledTask.WAIT);
            }
            runState = BenchStatus.RUNNING;
            lastStep = gameTime;
            return STEP;
        }
        int advance = (int) Math.min(Math.min(gameTime - lastStep, STEP), ticks - current.done);
        if (advance <= 0) {
            return STEP;
        }
        long mu = BenchCosts.step(current.option.mu(), ticks, current.done, current.done + advance);
        long medium = BenchCosts.step(current.option.medium(), ticks, current.done, current.done + advance);
        if (hub.energy().stored() < mu) {
            return pause(BenchStatus.NO_POWER, ScheduledTask.IDLE);
        }
        if (medium > 0) {
            FluidTank tank = hub.storage().tank();
            FluidKey key = tank.resource().orElse(null);
            if (key == null || tank.amount() < medium) {
                return pause(BenchStatus.NO_MEDIUM, ScheduledTask.WAIT);
            }
            try (Transaction transaction = Transaction.openRoot()) {
                if (!HubHandlers.extractExactly(tank, key, medium, transaction)) {
                    return pause(BenchStatus.NO_MEDIUM, ScheduledTask.WAIT);
                }
                transaction.commit();
            }
        }
        if (mu > 0) {
            hub.useEnergy(mu);
        }
        current.done += advance;
        lastStep = gameTime;
        setChanged();
        return current.done >= ticks ? finish(server, current) : STEP;
    }

    /** The run waits for {@code why}; the next step starts the clock again. */
    private int pause(BenchStatus why, int result) {
        if (runState != why) {
            runState = why;
            setChanged();
        }
        lastStep = -1;
        return result;
    }

    /**
     * The run is done: completes its cell for the team that started it. Research off or a cell the team lost a
     * requirement of keeps the run waiting; a cell the team has already (another bench finished it first) or that
     * changed (a datapack reload took it out or made it no bench cell) ends the run and gives back what Start took.
     */
    private int finish(ServerLevel server, Run current) {
        ResearchData data = Research.data(server.getServer(), FarmsResearch.TREE);
        ResearchTree.Entry entry = data.index().entry(current.entry).orElse(null);
        ExperimentOption option = entry == null ? null : experimentOf(entry);
        BenchStatus why = BenchStatus.ENDED_CHANGED;
        if (option != null) {
            Research.Result result = Research.complete(data.team(current.team), current.entry, option);
            if (result == Research.Result.OFF) {
                return pause(BenchStatus.RESEARCH_OFF, ScheduledTask.WAIT);
            }
            if (result == Research.Result.REQUIRES_OTHERS) {
                return pause(BenchStatus.WAITING, ScheduledTask.IDLE);
            }
            if (result == Research.Result.DONE) {
                why = null;
            } else if (result == Research.Result.ALREADY_COMPLETE) {
                why = BenchStatus.ENDED_COMPLETE;
            }
        }
        if (why != null) {
            LOGGER.info("Experiment bench at {}: {} ended without completing; what Start took goes back", worldPosition,
                    current.entry);
        }
        run = null;
        runState = BenchStatus.RUNNING;
        lastStep = -1;
        if (why != null) {
            giveBack(server, current.used);
        }
        ended = why;
        setChanged();
        return ScheduledTask.WAIT;
    }

    /**
     * Puts what Start took back: each stack into the slot it came from, an input's rest into the other input slots;
     * what does not fit drops above the bench.
     */
    private void giveBack(ServerLevel server, NonNullList<ItemStack> used) {
        for (int i = 0; i < used.size() && i < SLOTS; i++) {
            ItemStack stack = used.get(i).copy();
            if (stack.isEmpty()) {
                continue;
            }
            insert(i, stack);
            for (int slot = 0; i != SPECIMEN && slot < INPUTS && !stack.isEmpty(); slot++) {
                insert(slot, stack);
            }
            if (!stack.isEmpty()) {
                Containers.dropItemStack(server, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0,
                        worldPosition.getZ() + 0.5, stack);
            }
        }
    }

    /** Moves as much of {@code stack} as fits into {@code slot}, shrinking it. */
    private void insert(int slot, ItemStack stack) {
        ItemStack there = slots.getItem(slot);
        int room = slot == SPECIMEN ? 1 : stack.getMaxStackSize();
        if (there.isEmpty()) {
            slots.setItem(slot, stack.split(Math.min(room, stack.getCount())));
        } else if (ItemStack.isSameItemSameComponents(there, stack)) {
            int moved = Math.min(Math.max(0, room - there.getCount()), stack.getCount());
            if (moved > 0) {
                there.grow(moved);
                stack.shrink(moved);
                slots.setChanged();
            }
        }
    }

    /** Whether the bench holds nothing worth keeping on its dropped item. */
    public boolean isPristine() {
        return slots.isEmpty() && selected == null && run == null;
    }

    /** The bench's item with what it holds, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /**
     * Puts the slots, the selection and the run on {@code stack} (its block entity data); nothing for a pristine bench.
     * The owner stays behind: whoever places the item owns the bench.
     */
    public void writeContents(ItemStack stack, HolderLookup.Provider registries) {
        if (!isPristine()) {
            CompoundTag tag = saveCustomOnly(registries);
            tag.remove(OWNER);
            stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), tag));
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            FarmsTasks.group(server).add(task);
            if (run != null) {
                task.wake();
            }
        }
    }

    @Override
    public void setRemoved() {
        removeTask();
        lab = null;
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        removeTask();
        super.onChunkUnloaded();
    }

    private void removeTask() {
        TaskGroup group = task.group();
        if (group != null) {
            group.remove(task);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CompoundTag items = new CompoundTag();
        ContainerHelper.saveAllItems(items, slots.getItems(), registries);
        tag.put(ITEMS, items);
        UUID who = owner;
        if (who != null) {
            tag.putUUID(OWNER, who);
        }
        ResourceLocation pick = selected;
        if (pick != null) {
            tag.putString(SELECTED, pick.toString());
        }
        Run current = run;
        if (current != null) {
            Tag option = OPTION_CODEC.encodeStart(NbtOps.INSTANCE, current.option).getOrThrow();
            CompoundTag saved = new CompoundTag();
            saved.putString(RUN_ENTRY, current.entry.toString());
            saved.put(RUN_OPTION, option);
            saved.putInt(RUN_DONE, current.done);
            saved.putUUID(RUN_TEAM, current.team);
            CompoundTag used = new CompoundTag();
            ContainerHelper.saveAllItems(used, current.used, registries);
            saved.put(RUN_USED, used);
            tag.put(RUN, saved);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        slots.clearContent();
        ContainerHelper.loadAllItems(tag.getCompound(ITEMS), slots.getItems(), registries);
        owner = tag.hasUUID(OWNER) ? tag.getUUID(OWNER) : null;
        selected = tag.contains(SELECTED, Tag.TAG_STRING) ? ResourceLocation.tryParse(tag.getString(SELECTED)) : null;
        run = null;
        if (tag.contains(RUN, Tag.TAG_COMPOUND)) {
            CompoundTag saved = tag.getCompound(RUN);
            ResourceLocation entry = ResourceLocation.tryParse(saved.getString(RUN_ENTRY));
            ExperimentOption option = OPTION_CODEC.parse(NbtOps.INSTANCE, saved.get(RUN_OPTION))
                    .resultOrPartial(
                            error -> LOGGER.warn("Experiment bench at {}: unreadable run: {}", worldPosition, error))
                    .orElse(null);
            if (!saved.hasUUID(RUN_TEAM)) {
                LOGGER.warn("Experiment bench at {}: a run without a team is dropped", worldPosition);
            } else if (entry != null && option != null) {
                NonNullList<ItemStack> used = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
                ContainerHelper.loadAllItems(saved.getCompound(RUN_USED), used, registries);
                run = new Run(entry, option, saved.getUUID(RUN_TEAM), used, saved.getInt(RUN_DONE));
            }
        }
        runState = BenchStatus.RUNNING;
        lastStep = -1;
        ended = null;
        if (run != null && level instanceof ServerLevel) {
            task.wake();
        }
    }

    /** The bench's run in Farms' task group. */
    private final class BenchTask extends ScheduledTask {
        BenchTask() {
            super(TaskPriority.BACKGROUND);
        }

        @Override
        protected int run(TaskGroup group, long gameTime) {
            working = true;
            try {
                if (isRemoved() || !(level instanceof ServerLevel server)) {
                    return DONE;
                }
                return step(server, gameTime);
            } finally {
                working = false;
            }
        }
    }
}
