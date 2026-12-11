package dev.silencebound.maxtech.farms.forge;

import dev.silencebound.maxtech.farms.booster.CatalystItem;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.FarmsTasks;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.transfer.PortFaceMode;
import dev.silencebound.maxtech.lib.api.transfer.PortSettings;
import dev.silencebound.maxtech.lib.api.transfer.TransferPort;
import dev.silencebound.maxtech.lib.api.transfer.TransferPorts;
import java.util.EnumSet;
import dev.silencebound.maxtech.lib.api.recipe.ItemOutput;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeInput;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeLookup;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipePlan;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.save.SaveInput;
import dev.silencebound.maxtech.lib.api.save.SaveOutput;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.api.schedule.ScheduledTask;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskPriority;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.lib.shim.transfer.CombinedResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.RangedResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The bio-forge: two input slots (metal and flux), a biomass fuel slot, a result slot and a byproduct slot, running the
 * {@link BioForgeRecipes#TYPE} recipes on burning biomass. Nothing ticks: one task in Farms' group of the level does
 * the work and sleeps while there is none (no recipe, no fuel, no room), until a slot change wakes it. While a smelt
 * runs, the task does not step every tick either: it sleeps until the smelt or the burning biomass ends, whichever
 * comes first, and pays the ticks in between in one step (the bench's and the lab hub's way); reads for the screen add
 * the ticks since the last step.
 * <p>
 * A smelt burns fuel only while it runs: without a recipe, without room or without biomass the burn pauses and the
 * smelt keeps its progress. Inputs stay in their slots until the smelt ends; then one root transaction takes them and
 * puts the result and byproduct into their slots, all or nothing. Time while unloaded never counts.
 * <p>
 * The screen's Sides tab sets per face whether pipes and hoppers may put items in ("In": the inputs and the biomass,
 * each item into the slot that takes it) or take results out ("Out"), or neither; by default the top and the sides are
 * In and the bottom is Out (owner 2026-12-08). Biomass, which is also a flux, fills the fuel slot before an input. The
 * faces only expose the inventory: the forge never pushes or pulls by itself, so its {@link TransferPort} only holds
 * the face settings and is never started. A redstone mode ({@link RedstoneControl}) can stop it, and in Pulse each
 * pulse starts one smelt; a stopped smelt keeps its progress. Server thread only.
 */
public final class BioForgeBlockEntity extends BlockEntity {
    /** The first input slot. */
    public static final int INPUT_FIRST = 0;
    /** Input slots, metal and flux. */
    public static final int INPUTS = 2;
    /** The biomass fuel slot. */
    public static final int FUEL = 2;
    /** The result slot, the recipe's first output. */
    public static final int RESULT = 3;
    /** The byproduct slot, the recipe's second output. */
    public static final int BYPRODUCT = 4;
    /** Slots in all. */
    public static final int SIZE = 5;

    /** The slots' shape without the input filters, which need the level's recipes; client menus build from it. */
    public static final ItemSlots.Builder SHAPE = ItemSlots.builder(SIZE).input(INPUT_FIRST, INPUT_FIRST + INPUTS)
            .input(FUEL, FUEL + 1, BioForgeBlockEntity::isBiomass).output(RESULT, SIZE);

    private static final String PROGRESS = "progress";
    private static final String BURN_LEFT = "burn_left";
    private static final String BURN_TOTAL = "burn_total";
    private static final String RECIPE = "recipe";
    private static final String SIDES = "sides";
    private static final String REDSTONE = "redstone";
    private static final String LABEL = "label";
    /** New forges' faces: the top and the four sides In, the bottom Out. */
    public static final PortSettings DEFAULT_SIDES = defaultSides();

    private final ItemSlots slots = ItemSlots.builder(SIZE)
            .input(INPUT_FIRST, INPUT_FIRST + 1, stack -> acceptsInput(INPUT_FIRST, stack))
            .input(INPUT_FIRST + 1, INPUT_FIRST + 2, stack -> acceptsInput(INPUT_FIRST + 1, stack))
            .input(FUEL, FUEL + 1, BioForgeBlockEntity::isBiomass).output(RESULT, SIZE).build(this::slotChanged);
    private final MachineRecipePlan plan = new MachineRecipePlan(INPUTS, 0);
    private final Input input = new Input();
    private final Task task = new Task();
    private final RedstoneControl redstone = new RedstoneControl(this::setChanged, task::wake, true);
    /** The face settings of the Sides tab; never started, see the class comment. */
    private final TransferPort port = TransferPorts.builder()
            .items(slots, EnumSet.of(PortFaceMode.PUSH, PortFaceMode.PULL)).defaults(DEFAULT_SIDES)
            .onSettingsChanged(this::sidesChanged).build();
    private MachineLabel label = MachineLabel.NONE;
    private final MachineRecipeLookup lookup = new MachineRecipeLookup(BioForgeRecipes.TYPE,
            recipe -> BioForgeRecipes.adjust(recipe, smeltTicksSource()));
    private Function<ServerLevel, TaskGroup> groups = FarmsTasks::group;
    private IntSupplier smeltTicks = FarmsServerConfig::bioForgeSmeltTicks;
    private IntSupplier biomassBurnTicks = FarmsServerConfig::bioForgeBiomassBurnTicks;
    private @Nullable ServerLevel started;
    private @Nullable RecipeManager manager;
    private @Nullable RecipeHolder<MachineRecipe> current;
    /** The smelt's recipe id from a save, until the first lookup after the load decides whether the smelt goes on. */
    private @Nullable ResourceLocation savedRecipe;
    /** Ticks of the current smelt done, up to the last step. */
    private int progress;
    /** Burn ticks left of the biomass burning, up to the last step. */
    private int burnLeft;
    /** Burn ticks the burning biomass had in all. */
    private int burnTotal;
    /** Game time of the last step while a smelt runs; -1 while none runs, so a sleep never counts. */
    private long lastStep = -1;
    private boolean lookUp = true;
    /** The capability's views: all, the In faces' (inputs and biomass), the Out faces' (results); made on first use. */
    private ResourceHandler<ItemResource> @Nullable [] sides;
    /** Set while the task runs, so its own slot changes do not wake it again. */
    private boolean working;
    private BioForgeStatus status = BioForgeStatus.IDLE;

    public BioForgeBlockEntity(BlockPos pos, BlockState state) {
        super(BioForgeContent.BIO_FORGE_ENTITY.get(), pos, state);
    }

    /** Whether {@code stack} is biomass, the only fuel. */
    public static boolean isBiomass(ItemStack stack) {
        return stack.is(BioForgeContent.BIOMASS.get());
    }

    /**
     * Runs the task in {@code groups}' group of the level instead of Farms' (and restarts it there): a test counts this
     * forge's runs alone.
     */
    @VisibleForTesting
    public void useTasks(Function<ServerLevel, TaskGroup> newGroups) {
        this.groups = newGroups;
        ServerLevel at = started;
        if (at != null) {
            stop();
            start(at);
        }
    }

    /** Reads the smelt time and the biomass burn time from these instead of the server config: tests. */
    @VisibleForTesting
    public void useNumbers(IntSupplier ticks, IntSupplier burn) {
        this.smeltTicks = ticks;
        this.biomassBurnTicks = burn;
        lookup.clear();
        lookUp = true;
        task.wake();
    }

    private IntSupplier smeltTicksSource() {
        return smeltTicks;
    }

    /**
     * Whether input slot {@code slot} takes {@code stack}: some recipe of the level takes it, and the other input slot
     * does not hold the same item, so one kind of metal from a hopper cannot fill both slots and block the flux.
     */
    private boolean acceptsInput(int slot, ItemStack stack) {
        if (level == null || !BioForgeRecipes.takes(level.getRecipeManager(), stack)) {
            return false;
        }
        ItemStack other = slots.stack(slot == INPUT_FIRST ? INPUT_FIRST + 1 : INPUT_FIRST);
        return other.isEmpty() || !ItemStack.isSameItemSameComponents(other, stack);
    }

    /**
     * The item capability by side, set in the Sides tab: an In face takes inputs and biomass, an Out face gives the
     * result and byproduct, an off face has none (null); all slots (by role) without a side. Lib's handlers, so moves
     * take part in transactions.
     */
    public @Nullable ResourceHandler<ItemResource> itemHandler(@Nullable Direction side) {
        ResourceHandler<ItemResource>[] views = sides;
        if (views == null) {
            ResourceHandler<ItemResource> all = HubHandlers.playerItems(slots);
            views = newViews(all);
            sides = views;
        }
        if (side == null) {
            return views[0];
        }
        return switch (port.settings().mode(ResourceTypes.ITEM, side)) {
            case PULL -> views[1];
            case PUSH -> views[2];
            case OFF -> null;
        };
    }

    @SuppressWarnings("unchecked") // a generic array of handlers over the same slots
    private static ResourceHandler<ItemResource>[] newViews(ResourceHandler<ItemResource> all) {
        // The fuel slot first: biomass is also a flux, and a pipe's biomass should burn before it fills an input.
        ResourceHandler<ItemResource> in = new CombinedResourceHandler<>(
                List.of(RangedResourceHandler.ofSingleIndex(all, FUEL),
                        RangedResourceHandler.of(all, INPUT_FIRST, INPUT_FIRST + INPUTS)));
        return new ResourceHandler[]{all, in, RangedResourceHandler.of(all, RESULT, SIZE)};
    }

    private static PortSettings defaultSides() {
        PortSettings settings = PortSettings.EMPTY;
        for (Direction face : Direction.values()) {
            settings = settings.withMode(ResourceTypes.ITEM, face,
                    face == Direction.DOWN ? PortFaceMode.PUSH : PortFaceMode.PULL);
        }
        return settings;
    }

    /** The Sides tab's face settings; the screen sets them. */
    public TransferPort port() {
        return port;
    }

    /** The redstone mode and the signal at the forge. Server thread. */
    public RedstoneControl redstone() {
        return redstone;
    }

    /** The player's label for the forge; {@link MachineLabel#NONE} for none. */
    public MachineLabel label() {
        return label;
    }

    /** Sets the label, from the screen's Label tab; saves. Server thread. */
    public void setLabel(MachineLabel value) {
        if (!value.equals(label)) {
            label = value;
            setChanged();
        }
    }

    /** A face changed in the Sides tab: pipes and hoppers ask for the capability again. */
    private void sidesChanged() {
        setChanged();
        Level at = level;
        if (at != null && !at.isClientSide()) {
            at.invalidateCapabilities(worldPosition);
        }
    }

    /**
     * Queues one step, as a slot change does. The screen calls it on opening, so a forge left asleep across a datapack
     * reload (recipes changed, status stale) looks the recipe up again.
     */
    public void wake() {
        task.wake();
    }

    /** The five slots; see the slot constants. */
    public ItemSlots slots() {
        return slots;
    }

    /** What the forge is doing. */
    public BioForgeStatus status() {
        return status;
    }

    /** The recipe of the smelt in progress or about to start; empty without one. */
    public Optional<RecipeHolder<MachineRecipe>> recipe() {
        return Optional.ofNullable(current);
    }

    /** Ticks of the current smelt done, the ticks since the last step included. */
    public int progress() {
        return progress + pending();
    }

    /** Ticks a smelt of the current recipe takes; 0 without one. */
    public int progressTotal() {
        RecipeHolder<MachineRecipe> holder = current;
        return holder == null ? 0 : holder.value().duration();
    }

    /** Burn ticks left of the burning biomass, the ticks since the last step taken off. */
    public int burnLeft() {
        return burnLeft - pending();
    }

    /** Burn ticks the burning biomass had; 0 when none burns. */
    public int burnTotal() {
        return burnLeft > 0 ? burnTotal : 0;
    }

    /** Whole smelts the burning biomass and the fuel slot's biomass still give at the current numbers. */
    public int fuelSmelts() {
        long ticks = Math.max(1, smeltTicks.getAsInt());
        long fuel = burnLeft() + (long) slots.stack(FUEL).getCount() * burnPerBiomass();
        return (int) Math.min(Integer.MAX_VALUE, fuel / ticks);
    }

    private int burnPerBiomass() {
        return Math.max(1, biomassBurnTicks.getAsInt());
    }

    /** The ticks a running smelt has done since the last step, which the next step pays. */
    private int pending() {
        ServerLevel at = started;
        if (at == null || lastStep < 0 || status != BioForgeStatus.RUNNING) {
            return 0;
        }
        long elapsed = at.getGameTime() - lastStep;
        return (int) Math.max(0, Math.min(elapsed, Math.min(burnLeft, progressTotal() - progress)));
    }

    /** Pays the ticks since the last step: progress up, burn down. */
    private void settle(long now) {
        if (lastStep < 0 || status != BioForgeStatus.RUNNING) {
            return;
        }
        long elapsed = now - lastStep;
        int advance = (int) Math.max(0, Math.min(elapsed, Math.min(burnLeft, progressTotal() - progress)));
        lastStep = now;
        if (advance > 0) {
            progress += advance;
            burnLeft -= advance;
            setChanged();
        }
    }

    @SuppressWarnings("NullAway") // the slots call back only after construction
    private void slotChanged(int slot) {
        setChanged();
        if (working) {
            return;
        }
        if (slot >= INPUT_FIRST && slot < INPUT_FIRST + INPUTS) {
            lookUp = true;
            task.wake();
        } else if (slot == FUEL ? status == BioForgeStatus.NO_FUEL : status == BioForgeStatus.OUTPUT_FULL) {
            task.wake();
        }
    }

    /** Joins Farms' group of {@code level}; does nothing while started. */
    private void start(ServerLevel at) {
        if (started != null) {
            return;
        }
        started = at;
        lastStep = -1;
        lookUp = true;
        groups.apply(at).add(task);
    }

    /** Pays the smelt up to now and leaves the group; time from now on does not count. */
    private void stop() {
        ServerLevel at = started;
        if (at == null) {
            return;
        }
        settle(at.getGameTime());
        lastStep = -1;
        started = null;
        TaskGroup group = task.group();
        if (group != null) {
            group.remove(task);
        }
    }

    /** One step; see the class comment. Returns the task's next run. */
    @SuppressWarnings("ReferenceEquality") // a reload makes a new recipe manager; identity is the point
    private int step(ServerLevel at, long now) {
        settle(now);
        RecipeManager recipes = at.getRecipeManager();
        if (recipes != manager) {
            manager = recipes;
            lookUp = true;
        }
        if (lookUp) {
            lookUp = false;
            resolve(at);
        }
        RecipeHolder<MachineRecipe> holder = current;
        if (holder == null) {
            resetSmelt();
            redstone.runEnded();
            return pause(input.isEmpty() ? BioForgeStatus.IDLE : BioForgeStatus.NO_RECIPE);
        }
        if (!mayRun()) {
            return pause(BioForgeStatus.REDSTONE_OFF);
        }
        MachineRecipe recipe = holder.value();
        int total = recipe.duration();
        if (progress >= total) {
            if (!recipe.matches(input, at)) {
                // A change the listener missed; nothing was taken, so the smelt starts over on what is there.
                resetSmelt();
                lookUp = true;
                return ScheduledTask.NEXT_TICK;
            }
            if (!finish(at, recipe)) {
                progress = total;
                return pause(BioForgeStatus.OUTPUT_FULL);
            }
            progress = 0;
            setChanged();
            redstone.runEnded();
            resolve(at);
            holder = current;
            if (holder == null) {
                return pause(input.isEmpty() ? BioForgeStatus.IDLE : BioForgeStatus.NO_RECIPE);
            }
            if (!mayRun()) {
                return pause(BioForgeStatus.REDSTONE_OFF);
            }
            recipe = holder.value();
            total = recipe.duration();
        }
        if (progress == 0 && !roomFor(recipe)) {
            return pause(BioForgeStatus.OUTPUT_FULL);
        }
        if (burnLeft <= 0 && !ignite()) {
            return pause(BioForgeStatus.NO_FUEL);
        }
        lastStep = now;
        setStatus(BioForgeStatus.RUNNING);
        setLit(true);
        int delay = Math.min(burnLeft, total - progress);
        return Math.max(ScheduledTask.NEXT_TICK, delay);
    }

    /**
     * Whether the redstone mode lets the smelt go on or start. In Pulse a smelt that started on a pulse keeps going,
     * and the next one takes the next waiting pulse.
     */
    private boolean mayRun() {
        return redstone.pulseRunning() || redstone.tryStartRun();
    }

    /** Burns one biomass from the fuel slot; false when the slot holds none. */
    private boolean ignite() {
        if (!isBiomass(slots.stack(FUEL)) || slots.extract(FUEL, 1, false) != 1) {
            return false;
        }
        burnTotal = burnPerBiomass();
        burnLeft = burnTotal;
        setChanged();
        return true;
    }

    /**
     * Looks the recipe up for the current inputs. The smelt keeps its progress only for the same recipe id as before
     * (or as saved, after a load); any other result resets it.
     */
    private void resolve(ServerLevel at) {
        RecipeHolder<MachineRecipe> next = input.isEmpty() ? null : lookup.find(at, input).orElse(null);
        RecipeHolder<MachineRecipe> previous = current;
        ResourceLocation keep = previous != null ? previous.id() : savedRecipe;
        savedRecipe = null;
        if (next == null || keep == null || !next.id().equals(keep)) {
            resetSmelt();
        }
        current = next;
    }

    /** Drops the smelt's progress; the inputs were never taken, so nothing is lost. The burning biomass burns on. */
    private void resetSmelt() {
        if (progress != 0) {
            progress = 0;
            setChanged();
        }
    }

    /**
     * Whether every output of {@code recipe} at its full count fits its slot; rolled back, so nothing moves. Stricter
     * than {@link #finish}: a byproduct with a chance below 1 also needs room for its full count, so a full byproduct
     * slot blocks the smelt even on a roll of 0. That keeps a smelt from ever ending half done; do not relax it.
     */
    private boolean roomFor(MachineRecipe recipe) {
        ResourceHandler<ItemResource> handler = HubHandlers.machineItems(slots);
        try (Transaction transaction = Transaction.openRoot()) {
            List<ItemOutput> outputs = recipe.outputs();
            for (int i = 0; i < outputs.size(); i++) {
                ItemOutput output = outputs.get(i);
                int count = output.item().count();
                if (handler.insert(RESULT + i, ItemResource.of(result(output)), count, transaction) != count) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Takes the planned inputs and puts out the rolled outputs, each into its own slot, in one root transaction; false
     * with nothing moved.
     */
    private boolean finish(ServerLevel at, MachineRecipe recipe) {
        ResourceHandler<ItemResource> handler = HubHandlers.machineItems(slots);
        // Worked out before the inputs go: an upgraded catalyst keeps the wear of the one it was made from.
        List<ItemOutput> outputs = recipe.outputs();
        ItemStack[] results = new ItemStack[outputs.size()];
        for (int i = 0; i < results.length; i++) {
            results[i] = result(outputs.get(i));
        }
        try (Transaction transaction = Transaction.openRoot()) {
            for (int i = 0; i < INPUTS; i++) {
                int count = plan.items(i);
                if (count > 0) {
                    int slot = INPUT_FIRST + i;
                    ItemResource held = handler.getResource(slot);
                    if (held.isEmpty() || handler.extract(slot, held, count, transaction) != count) {
                        return false;
                    }
                }
            }
            for (int i = 0; i < outputs.size(); i++) {
                int count = outputs.get(i).roll(at.getRandom());
                if (count > 0 && handler.insert(RESULT + i, ItemResource.of(results[i]), count, transaction) != count) {
                    return false;
                }
            }
            transaction.commit();
            return true;
        }
    }

    /** What {@code output} puts out from the inputs held now. */
    private ItemStack result(ItemOutput output) {
        return CatalystItem.keepWear(output.item().create(), slots, INPUT_FIRST, INPUTS);
    }

    /** Sleeps in {@code next} until a slot change; the burn pauses. */
    private int pause(BioForgeStatus next) {
        lastStep = -1;
        setStatus(next);
        setLit(false);
        return ScheduledTask.WAIT;
    }

    private void setStatus(BioForgeStatus next) {
        status = next;
    }

    /** Shows the fire while a smelt runs. */
    private void setLit(boolean lit) {
        BlockState state = getBlockState();
        if (level != null && state.hasProperty(BioForgeBlock.LIT) && state.getValue(BioForgeBlock.LIT) != lit) {
            level.setBlock(worldPosition, state.setValue(BioForgeBlock.LIT, lit), Block.UPDATE_CLIENTS);
        }
    }

    /** Whether the forge holds nothing worth keeping on its dropped item. */
    public boolean isPristine() {
        for (int slot = 0; slot < SIZE; slot++) {
            if (!slots.stack(slot).isEmpty() || slots.unknown(slot)) {
                return false;
            }
        }
        return slots.overflow().isEmpty() && progress() == 0 && burnLeft() <= 0
                && redstone.mode() == RedstoneMode.IGNORE && redstone.overflow() == PulseOverflow.DROP
                && label.isEmpty() && port.settings().equals(DEFAULT_SIDES);
    }

    /** The forge's item with what it holds, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /** Puts what the forge holds on {@code stack} (its block entity data); nothing for a pristine forge. */
    public void writeContents(ItemStack stack, HolderLookup.Provider registries) {
        if (!isPristine()) {
            stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), saveCustomOnly(registries)));
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            redstone.start(server, worldPosition);
            start(server);
        }
    }

    @Override
    public void setRemoved() {
        stop();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        stop();
        super.onChunkUnloaded();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), portRegistries, tag);
        super.saveAdditional(tag, portRegistries);
        slots.save(SaveViews.output(out.child("items")));
        SaveOutput forge = SaveViews.output(out.child("forge"));
        int done = progress();
        int left = burnLeft();
        if (done > 0) {
            forge.putInt(PROGRESS, done);
        }
        if (left > 0) {
            forge.putInt(BURN_LEFT, left);
            forge.putInt(BURN_TOTAL, burnTotal);
        }
        RecipeHolder<MachineRecipe> holder = current;
        ResourceLocation id = holder != null ? holder.id() : savedRecipe;
        if (id != null && done > 0) {
            forge.putString(RECIPE, id.toString());
        }
        port.save(SaveViews.output(out.child(SIDES)));
        redstone.save(SaveViews.output(out.child(REDSTONE)));
        if (!label.isEmpty()) {
            out.store(LABEL, MachineLabel.CODEC, label);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueInput in = TagValueInput.create(PortSaving.reporter(this), portRegistries, tag);
        super.loadAdditional(tag, portRegistries);
        in.child("items").map(SaveViews::input).ifPresent(slots::load);
        SaveInput forge = in.child("forge").map(SaveViews::input).orElse(null);
        progress = forge == null ? 0 : Math.max(0, forge.getIntOr(PROGRESS, 0));
        burnLeft = forge == null ? 0 : Math.max(0, forge.getIntOr(BURN_LEFT, 0));
        burnTotal = forge == null ? 0 : Math.max(burnLeft, forge.getIntOr(BURN_TOTAL, 0));
        String saved = forge == null ? "" : forge.getStringOr(RECIPE, "");
        savedRecipe = saved.isEmpty() ? null : ResourceLocation.tryParse(saved);
        in.child(SIDES).map(SaveViews::input).ifPresent(port::load);
        in.child(REDSTONE).map(SaveViews::input).ifPresent(redstone::load);
        label = in.read(LABEL, MachineLabel.CODEC).orElse(MachineLabel.NONE);
        current = null;
        lastStep = -1;
        lookUp = true;
        status = BioForgeStatus.IDLE;
        task.wake();
    }

    /** The live view recipes match against: the two input slots. */
    private final class Input implements MachineRecipeInput {
        @Override
        public String mode() {
            return "";
        }

        @Override
        public int inputSlots() {
            return INPUTS;
        }

        @Override
        public int catalystSlots() {
            return 0;
        }

        @Override
        public ItemStack getItem(int index) {
            return slots.stack(INPUT_FIRST + index);
        }

        @Override
        public int inputTanks() {
            return 0;
        }

        @Override
        public Optional<StoredKey<?>> tankResource(int tank) {
            return Optional.empty();
        }

        @Override
        public long tankAmount(int tank) {
            return 0;
        }

        @Override
        public MachineRecipePlan plan() {
            return plan;
        }
    }

    /** Runs the forge's steps in its group. */
    private final class Task extends ScheduledTask {
        Task() {
            super(TaskPriority.BACKGROUND);
        }

        @Override
        protected int run(TaskGroup group, long gameTime) {
            ServerLevel at = started;
            if (at == null || isRemoved()) {
                return DONE;
            }
            working = true;
            try {
                return step(at, gameTime);
            } finally {
                working = false;
            }
        }
    }
}
