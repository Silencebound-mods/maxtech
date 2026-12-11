package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.FarmsTasks;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.rack.RackPlot;
import dev.silencebound.maxtech.farms.lab.LabMachine;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.nutrient.CanisterItem;
import dev.silencebound.maxtech.farms.nutrient.NutrientTags;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatCage;
import dev.silencebound.maxtech.farms.vat.VatControllerBlockEntity;
import dev.silencebound.maxtech.lib.api.info.BlockInfoProvider;
import dev.silencebound.maxtech.lib.api.info.BlockInfoRequest;
import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Waiters;
import dev.silencebound.maxtech.lib.api.schedule.ScheduledTask;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskPriority;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
// PLATFORM-LEAK: NeoForge's transfer api drains a canister in the canister slot into the gel tank.
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandlerUtil;
import dev.silencebound.maxtech.lib.shim.transfer.access.ItemAccess;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The Gene Bridge (Farms PRD 7, FM7 item 3a, mockup A): one block between two parent specimen blocks on opposite faces
 * (a mineral vat, or any cage or controller block of a gel vat; owner 2026-12-11, open choice 4a) whose specimens have
 * the same kind and target (3a). Each run uses {@code breeding.gelPerOffspring} of nucleotide gel from the bridge's own
 * tank, paid when it starts, and {@code breeding.muPerTick} from the hub of the lab whose tubes touch it, step by step,
 * for {@code breeding.ticksPerOffspring}; then it puts one offspring ({@link Breeding}, capped by {@link BreedingCap})
 * into its output slot and starts again while gel lasts and the slot is empty (6a, no vial). The parents stay and pause
 * while a run goes on ({@link BridgeHold}). The tank fills from any pipe or fluid container ({@link GelTankHandler})
 * and from a canister in the canister slot (2a); tubes carry only MU.
 * <p>
 * As a cell of a soil rack or stall row ({@link BridgeCells}, FM7 item 4) it breeds the two plots beside it along the
 * row instead, both of its own formed rack, and runs on the MU of the lab its rack's controller joins; the plots wake
 * it when their specimen, hold or rack changes.
 * <p>
 * Nothing ticks: the run is one task in Farms' group that steps every {@link #STEP} ticks while it runs. It waits with
 * no timer for a lab, gel, an empty output or parents beside it (block, slot, tank and lab events wake it), and backs
 * off while it waits for MU (the hub has no MU event), for a parent another bridge holds, or for the parents' specimens
 * to change (a parent tells no bridge when its specimen changes). A run that waits keeps its progress and paid gel; one
 * waiting for MU or a lab keeps the parents paused. The slots, tank, run and progress are saved and travel on the
 * dropped item, so a broken bridge loses nothing; the owner (for the generation cap) stays behind. Server thread only.
 */
public final class GeneBridgeBlockEntity extends BlockEntity implements LabMachine, Owned, BlockInfoProvider {
    /** The canister slot: its gel drains into the tank. */
    public static final int CANISTER = 0;
    /** The offspring slot. */
    public static final int OUTPUT = 1;
    /** Ticks between the steps of a run; each step pays its MU. */
    public static final int STEP = 20;

    private static final String ITEMS = "items";
    private static final String GEL = "gel";
    private static final String RUNNING = "running";
    private static final String PROGRESS = "progress";
    private static final String OWNER = "owner";
    /** Pairs of opposite faces in the order they are tried: along x, along z, then up and down. */
    private static final Direction[][] AXES = {{Direction.WEST, Direction.EAST}, {Direction.NORTH, Direction.SOUTH},
            {Direction.DOWN, Direction.UP}};

    private final ItemSlots slots = ItemSlots.builder(2)
            .input(CANISTER, CANISTER + 1, GeneBridgeBlockEntity::isCanister).limit(CANISTER, CANISTER + 1, 1)
            .output(OUTPUT, OUTPUT + 1).limit(OUTPUT, OUTPUT + 1, 1).build(this::slotChanged);
    private final FluidTank gel;
    private final BridgeTask task = new BridgeTask();
    private @Nullable ResourceHandler<FluidResource> fluidHandler;
    private OwnerRecord owner = OwnerRecord.UNOWNED;
    private RandomSource random = RandomSource.create();
    /** Whether a run has paid its gel and not yet put out its offspring. */
    private boolean running;
    /** Ticks of the run done so far. */
    private int progress;
    /** Game time of the run's last step, or -1 when the next step only starts the clock again. */
    private long lastStep = -1;
    /** Why the bridge waits, or {@link BridgeStatus#RUNNING}; not saved, the next step sets it again. */
    private BridgeStatus status = BridgeStatus.NO_PARENTS;
    /** The parents found beside the bridge, or null while they are not known or not there. */
    private @Nullable BreedingParent first;
    private @Nullable BreedingParent second;
    /** Whether the parents are looked for again on the next step (a neighbour changed). */
    private boolean parentsStale = true;
    /** Whether the canister slot may hold gel the tank has room for. */
    private boolean canisterDirty = true;
    private @Nullable LabNetwork lab;
    /** Set while the task runs, so the changes it makes do not wake it again. */
    private boolean working;
    private long offspringMade;
    /** The gate the bridge sleeps on while it is not researched, null otherwise. */
    private @Nullable Gate waitingOn;
    private final Runnable researchWake = this::researchMayHaveChanged;

    public GeneBridgeBlockEntity(BlockPos pos, BlockState state) {
        super(BreedingContent.GENE_BRIDGE_ENTITY.get(), pos, state);
        gel = FluidTank.create(FarmsServerConfig.breedingTankCapacity(), key -> key.fluid().is(NutrientTags.GEL),
                this::gelChanged);
    }

    private static boolean isCanister(ItemStack stack) {
        return stack.getItem() instanceof CanisterItem;
    }

    /** The canister ({@link #CANISTER}) and offspring ({@link #OUTPUT}) slots. */
    public ItemSlots slots() {
        return slots;
    }

    /** The gel tank. */
    public FluidTank gel() {
        return gel;
    }

    /** The gel tank for pipes and containers: takes gel, gives nothing. */
    public ResourceHandler<FluidResource> fluidHandler() {
        ResourceHandler<FluidResource> handler = fluidHandler;
        if (handler == null) {
            handler = new GelTankHandler(HubHandlers.fluids(gel));
            fluidHandler = handler;
        }
        return handler;
    }

    /** The slots for automation, roles applied: canisters go in, offspring come out. */
    public ResourceHandler<ItemResource> itemHandler() {
        return HubHandlers.playerItems(slots);
    }

    /** Why the bridge waits, or {@link BridgeStatus#RUNNING}, as of its last step. */
    public BridgeStatus status() {
        return status;
    }

    /** Lang key of the run's progress bar text: the percent done. */
    public static final String INFO_PROGRESS_KEY = "info.maxtech_farms.gene_bridge.progress";
    /** Lang key of the parents line (full detail): the two parents' names. */
    public static final String INFO_PARENTS_KEY = "info.maxtech_farms.gene_bridge.parents";
    /** Lang key of the gel bar text: the tank's gel against its capacity. */
    public static final String INFO_GEL_KEY = "info.maxtech_farms.gene_bridge.gel";
    private static final int GEL_RGB = 0x7FD6B2;

    /**
     * The overlay and scanner lines (a cell or the one-block bridge alike): the status, the run's progress while one
     * goes on, the gel tank, and for the full detail the parents as of the last step. Reads fields only; nothing looks
     * anything up.
     */
    @Override
    public void addInfo(BlockInfoRequest request, BlockInfoSink sink) {
        BridgeStatus current = status;
        sink.status(switch (current.tone()) {
            case OK -> BlockInfoSink.Tone.GOOD;
            case WARN -> BlockInfoSink.Tone.WARN;
            case ERROR -> BlockInfoSink.Tone.BAD;
            case OFF -> BlockInfoSink.Tone.DIM;
        }, Component.translatable(current.translationKey()));
        int ticks = Math.max(1, FarmsServerConfig.breedingTicksPerOffspring());
        if (running) {
            sink.progress(Component.translatable(INFO_PROGRESS_KEY, InfoFormat.percent(progress, ticks)), progress,
                    ticks, BlockInfoSink.Tone.GOOD.rgb());
        }
        sink.progress(Component.translatable(INFO_GEL_KEY, InfoFormat.number(gel.amount()),
                InfoFormat.number(gel.capacity())), gel.amount(), gel.capacity(), GEL_RGB);
        if (request.detail() == BlockInfoRequest.Detail.FULL) {
            BreedingParent one = first;
            BreedingParent other = second;
            if (one != null && other != null) {
                sink.line(Component.translatable(INFO_PARENTS_KEY, one.specimen().getHoverName(),
                        other.specimen().getHoverName()));
            }
        }
    }

    /** Whether a run goes on (its gel paid, its offspring not yet out). */
    public boolean isRunning() {
        return running;
    }

    /** Ticks of the current run done. */
    public int progress() {
        return progress;
    }

    /** Offspring this block entity has made, for tests. */
    @VisibleForTesting
    public long offspringMade() {
        return offspringMade;
    }

    /** Rolls offspring with {@code value} from now on; for tests that need a known outcome. */
    @VisibleForTesting
    public void useRandom(RandomSource value) {
        random = value;
    }

    /** The task, for tests. */
    @VisibleForTesting
    public ScheduledTask task() {
        return task;
    }

    @Override
    public OwnerRecord ownerRecord() {
        return owner;
    }

    /** Sets the owner, whose team's research caps the offspring's generation. */
    public void setOwner(OwnerRecord value) {
        if (!value.equals(owner)) {
            owner = value;
            setChanged();
            stopWaiting();
            wakeIfWaiting();
        }
    }

    /** The placing player owns the bridge, unless the placed item brought an owner. */
    void placedBy(OwnerRecord placer) {
        if (!owner.isOwned()) {
            setOwner(placer);
        }
    }

    // ---- lab

    /** The hub of the bridge's lab, or null without one. */
    private @Nullable LabHubBlockEntity labHub() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? null : current.hubOrNull();
    }

    /** The lab whose tubes touch the bridge, or empty. */
    public Optional<LabNetwork> lab() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? Optional.empty() : Optional.of(current);
    }

    @Override
    public void setLab(LabNetwork network, boolean joined) {
        if (joined) {
            lab = network;
        } else if (lab == network) {
            lab = null;
        }
        wakeIfWaiting();
    }

    /** Only a bridge waiting for a hub or MU wakes: the hub's tank changes with every cycle of the lab. */
    @Override
    public void labChanged() {
        if (status == BridgeStatus.NO_LAB || status == BridgeStatus.NO_POWER) {
            wakeIfWaiting();
        }
    }

    /**
     * A block beside the bridge changed, or a parent did (its specimen, its hold, it loaded): the parents are looked
     * for again. Called by the block and {@link GeneBridges}.
     */
    void neighbourChanged() {
        parentsStale = true;
        wakeIfWaiting();
    }

    @SuppressWarnings("NullAway") // the slots call back only after construction
    private void slotChanged(int slot) {
        setChanged();
        if (slot == CANISTER) {
            canisterDirty = true;
        }
        wakeIfWaiting();
    }

    @SuppressWarnings("NullAway") // see slotChanged
    private void gelChanged() {
        setChanged();
        wakeIfWaiting();
    }

    /** Wakes a bridge that waits; a stepping run stays on its cadence. */
    private void wakeIfWaiting() {
        if (!working && status != BridgeStatus.RUNNING) {
            task.wake();
        }
    }

    // ---- parents

    /** The parents, as of the last step; empty while there are none. */
    public Optional<BreedingParent> firstParent() {
        return Optional.ofNullable(first);
    }

    /** The other parent, as {@link #firstParent()}. */
    public Optional<BreedingParent> secondParent() {
        return Optional.ofNullable(second);
    }

    /** Whether the bridge is a cell's lower half in a soil rack or stall row (FM7 item 4), not the one-block bridge. */
    public boolean isCell() {
        BlockState state = getBlockState();
        return state.hasProperty(GeneBridgeBlock.HALF) && state.getValue(GeneBridgeBlock.HALF) == BridgeHalf.LOWER;
    }

    // The parents are blocks; the same block twice (a vat on both sides) is the point of the check.
    @SuppressWarnings("ReferenceEquality")
    private void findParents(ServerLevel at) {
        BreedingParent foundFirst = null;
        BreedingParent foundSecond = null;
        if (isCell()) {
            // A cell breeds the two plots beside it along the row, both of one formed rack (open choice 7a).
            for (Direction[] pair : BridgeCells.ROW_AXES) {
                RackPlot<?> one = BridgeCells.plotBeside(at, worldPosition, pair[0]);
                RackPlot<?> other = one == null ? null : BridgeCells.plotBeside(at, worldPosition, pair[1]);
                if (one != null && other != null && one != other && one.rack() != null && one.rack() == other.rack()) {
                    foundFirst = one.breedingParent();
                    foundSecond = other.breedingParent();
                    break;
                }
            }
        } else {
            for (Direction[] pair : AXES) {
                BreedingParent one = parentAt(at, worldPosition.relative(pair[0]));
                BreedingParent other = one == null ? null : parentAt(at, worldPosition.relative(pair[1]));
                if (one != null && other != null && one != other) {
                    foundFirst = one;
                    foundSecond = other;
                    break;
                }
            }
        }
        if (foundFirst != first || foundSecond != second) {
            releaseParents();
            first = foundFirst;
            second = foundSecond;
        }
        parentsStale = false;
    }

    /** The parent block at {@code pos}, or null; a neighbour in an unloaded chunk counts as none. */
    private static @Nullable BreedingParent parentAt(ServerLevel at, BlockPos pos) {
        if (!at.isLoaded(pos)) {
            return null;
        }
        BlockEntity entity = at.getBlockEntity(pos);
        if (entity instanceof BreedingParent parent && !entity.isRemoved()) {
            return parent;
        }
        if ((entity == null || entity instanceof VatControllerBlockEntity)
                && VatCage.isVatBlock(at.getBlockState(pos))) {
            GelVat vat = VatCage.vatAt(at, pos).orElse(null);
            return vat;
        }
        return null;
    }

    private static @Nullable Specimen data(BreedingParent parent) {
        ItemStack stack = parent.specimen();
        return stack.isEmpty() ? null : SpecimenItem.data(stack);
    }

    private void hold(BreedingParent parent) {
        if (parent.bridgeHold().take(this)) {
            parent.bridgeHoldChanged();
        }
    }

    /** Lets both parents go, if this bridge holds them; they run again. */
    private void releaseParents() {
        BreedingParent one = first;
        if (one != null && one.bridgeHold().release(this)) {
            one.bridgeHoldChanged();
        }
        BreedingParent other = second;
        if (other != null && other.bridgeHold().release(this)) {
            other.bridgeHoldChanged();
        }
    }

    // ---- the run

    /** One step of the run, or why it waits; see the class comment. */
    private int step(ServerLevel at, long gameTime) {
        drainCanister();
        if (!running && !FarmsGates.GENE_BRIDGE.test(at, owner)) {
            // Nothing is paid or held: the bridge sleeps until the owner's team has the unlock.
            Gate gate = FarmsGates.GENE_BRIDGE.deciding(at.getServer());
            if (gate != null && waitingOn != gate) {
                stopWaiting();
                Waiters.add(gate, this, researchWake);
                waitingOn = gate;
            }
            return pause(BridgeStatus.NEEDS_RESEARCH, ScheduledTask.WAIT, false);
        }
        stopWaiting();
        BreedingParent one = first;
        BreedingParent other = second;
        if (parentsStale || one == null || other == null || !one.isAlive() || !other.isAlive()) {
            findParents(at);
            one = first;
            other = second;
        }
        if (one == null || other == null) {
            return pause(isCell() ? BridgeStatus.NEEDS_PLOTS : BridgeStatus.NO_PARENTS, ScheduledTask.WAIT, false);
        }
        Specimen a = data(one);
        Specimen b = data(other);
        if (a == null || b == null) {
            return pause(BridgeStatus.EMPTY_PARENT, ScheduledTask.WAIT, false);
        }
        if (!Breeding.canBreed(a, b)) {
            return pause(BridgeStatus.DIFFERENT_TARGETS, ScheduledTask.WAIT, false);
        }
        if (!one.bridgeHold().freeFor(this) || !other.bridgeHold().freeFor(this)) {
            return pause(BridgeStatus.PARENT_BUSY, ScheduledTask.WAIT, false);
        }
        if (!running) {
            if (!slots.stack(OUTPUT).isEmpty() || slots.unknown(OUTPUT)) {
                return pause(BridgeStatus.OUTPUT_FULL, ScheduledTask.WAIT, false);
            }
            if (labHub() == null) {
                return pause(BridgeStatus.NO_LAB, ScheduledTask.WAIT, false);
            }
            if (!payGel()) {
                return pause(BridgeStatus.NO_GEL, ScheduledTask.WAIT, false);
            }
            running = true;
            progress = 0;
            lastStep = -1;
            setChanged();
        }
        hold(one);
        hold(other);
        LabHubBlockEntity hub = labHub();
        if (hub == null) {
            return pause(BridgeStatus.NO_LAB, ScheduledTask.WAIT, true);
        }
        int ticks = FarmsServerConfig.breedingTicksPerOffspring();
        if (progress >= ticks) {
            return finish(at, a, b);
        }
        long muPerTick = FarmsServerConfig.breedingMuPerTick();
        if (lastStep < 0 || status != BridgeStatus.RUNNING) {
            // The clock starts now: the time before (waiting, or before the run) is not paid for or counted. It starts
            // only with a whole step's MU in the hub, so a nearly empty hub does not flip the status every step.
            if (muPerTick > 0 && hub.energy().stored() < muPerTick * Math.min(STEP, ticks - progress)) {
                return pause(BridgeStatus.NO_POWER, ScheduledTask.IDLE, true);
            }
            status = BridgeStatus.RUNNING;
            lastStep = gameTime;
            return STEP;
        }
        int advance = (int) Math.min(Math.min(gameTime - lastStep, STEP), ticks - progress);
        if (advance <= 0) {
            return STEP;
        }
        long mu = muPerTick * advance;
        if (hub.energy().stored() < mu) {
            return pause(BridgeStatus.NO_POWER, ScheduledTask.IDLE, true);
        }
        if (mu > 0) {
            hub.useEnergy(mu);
        }
        progress += advance;
        lastStep = gameTime;
        setChanged();
        return progress >= ticks ? finish(at, a, b) : STEP;
    }

    /**
     * The bridge waits for {@code why}; the next step starts the clock again. The parents run again unless the run
     * waits with them ({@code keepParents}: for MU or a lab).
     */
    private int pause(BridgeStatus why, int result, boolean keepParents) {
        if (!keepParents) {
            releaseParents();
        }
        status = why;
        lastStep = -1;
        return result;
    }

    private void stopWaiting() {
        if (waitingOn != null) {
            Waiters.removeAll(this);
            waitingOn = null;
        }
    }

    private void researchMayHaveChanged() {
        waitingOn = null;
        task.wake();
    }

    /** Takes one offspring's gel out of the tank; whether there was enough. */
    private boolean payGel() {
        long need = FarmsServerConfig.breedingGelPerOffspring();
        if (need <= 0) {
            return true;
        }
        FluidKey key = gel.resource().orElse(null);
        if (key == null || gel.amount() < need) {
            return false;
        }
        try (Transaction transaction = Transaction.openRoot()) {
            if (!HubHandlers.extractExactly(gel, key, need, transaction)) {
                return false;
            }
            transaction.commit();
        }
        canisterDirty = true;
        return true;
    }

    /** Moves what gel the tank has room for out of the canister in the canister slot. */
    private void drainCanister() {
        if (!canisterDirty) {
            return;
        }
        canisterDirty = false;
        if (slots.stack(CANISTER).isEmpty() || gel.amount() >= gel.capacity()) {
            return;
        }
        ItemAccess access = ItemAccess.forHandlerIndex(HubHandlers.machineItems(slots), CANISTER);
        ResourceHandler<FluidResource> canister = access.getCapability(Capabilities.Fluid.ITEM);
        if (canister == null) {
            return;
        }
        try (Transaction transaction = Transaction.openRoot()) {
            int moved = ResourceHandlerUtil.move(canister, HubHandlers.fluids(gel),
                    resource -> resource.getFluid().is(NutrientTags.GEL), Integer.MAX_VALUE, transaction);
            if (moved > 0) {
                transaction.commit();
            }
        }
    }

    /** The run is done: one offspring into the output slot, the parents go back to work, and the next run may start. */
    private int finish(ServerLevel at, Specimen a, Specimen b) {
        if (!slots.stack(OUTPUT).isEmpty() || slots.unknown(OUTPUT)) {
            return pause(BridgeStatus.OUTPUT_FULL, ScheduledTask.WAIT, false);
        }
        int cap = BreedingCap.of(at, owner, a.kind());
        Specimen child = Breeding.offspring(a, b, cap, FarmsServerConfig.breedingChances(), random);
        slots.set(OUTPUT, SpecimenItem.of(child));
        offspringMade++;
        running = false;
        progress = 0;
        lastStep = -1;
        releaseParents();
        setChanged();
        return ScheduledTask.NEXT_TICK;
    }

    // ---- drops and life cycle

    /** Whether the bridge holds nothing worth keeping on its dropped item. */
    public boolean isPristine() {
        return slots.stack(CANISTER).isEmpty() && !slots.unknown(CANISTER) && slots.stack(OUTPUT).isEmpty()
                && !slots.unknown(OUTPUT) && slots.overflow().isEmpty() && gel.amount() == 0 && !gel.unknown()
                && !running;
    }

    /** The bridge's item with what it holds, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /**
     * Puts the slots, the gel and the run on {@code stack} (its block entity data); nothing for a pristine bridge. The
     * owner stays behind: whoever places the item owns the bridge.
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
            parentsStale = true;
            task.wake();
            // A bridge loaded after the tubes beside it (its chunk, or a reload) joins their lab; a cell joins its
            // rack's.
            LabTubes.neighbourChanged(server, worldPosition);
            if (isCell()) {
                BridgeCells.cellLoaded(server, worldPosition);
            }
        }
    }

    @Override
    public void setRemoved() {
        stopWaiting();
        leave();
        lab = null;
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        leave();
        super.onChunkUnloaded();
    }

    /** The bridge is gone or unloading: it leaves its group and lets its parents go. */
    private void leave() {
        stopWaiting();
        TaskGroup group = task.group();
        if (group != null) {
            group.remove(task);
        }
        releaseParents();
        first = null;
        second = null;
        parentsStale = true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), registries, tag);
        slots.save(SaveViews.output(out.child(ITEMS)));
        gel.save(SaveViews.output(out.child(GEL)));
        if (running) {
            out.putBoolean(RUNNING, true);
            out.putInt(PROGRESS, progress);
        }
        if (owner.isOwned()) {
            out.store(OWNER, UUIDUtil.CODEC, owner.owner());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ValueInput in = TagValueInput.create(PortSaving.reporter(this), registries, tag);
        in.child(ITEMS).map(SaveViews::input).ifPresent(slots::load);
        in.child(GEL).map(SaveViews::input).ifPresent(gel::load);
        running = Nbt.getBooleanOr(in, RUNNING, false);
        progress = running ? Math.max(0, Nbt.getIntOr(in, PROGRESS, 0)) : 0;
        OwnerRecord saved = in.read(OWNER, UUIDUtil.CODEC).map(GelVat::ownedBy).orElse(OwnerRecord.UNOWNED);
        if (saved.isOwned() || !owner.isOwned()) {
            owner = saved;
        }
        lastStep = -1;
        status = BridgeStatus.NO_PARENTS;
        canisterDirty = true;
        parentsStale = true;
    }

    /** The bridge's run in Farms' task group. */
    private final class BridgeTask extends ScheduledTask {
        BridgeTask() {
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
