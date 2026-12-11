package dev.silencebound.maxtech.farms.mixer;

import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.FarmsTasks;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientTags;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.energy.EnergyEndpoint;
import dev.silencebound.maxtech.lib.api.energy.EnergyPriority;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.machine.MachineProcess;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The mixer: a water tank, one input slot (the tier's additive or nucleotide mix) and an output tank for medium or
 * nucleotide gel, run by Lib's {@link MachineProcess} on the {@link MixerRecipes#TYPE} recipes. Nothing ticks: the
 * process is one task in Farms' group that sleeps without a recipe, without power or with a full medium tank, and wakes
 * on a slot or tank change. Power is MU through a consumer endpoint: a lab tube beside the mixer joins it to the lab's
 * energy network (the hub's MU store), and Lib's energy networks reach it through the endpoint capability. Server
 * thread only.
 */
public final class MixerBlockEntity extends BlockEntity {
    /** The single input slot. */
    public static final int INPUT = 0;

    private final EnergyEndpoint energy = EnergyEndpoint.consumer(EnergyPriority.DEFAULT);
    private final ItemSlots slots = ItemSlots.builder(1).input(INPUT, 1, this::isIngredient).build(this::slotChanged);
    private final FluidTank water;
    private final FluidTank medium;
    private final MachineProcess process;
    private @Nullable MixerFluidHandler fluidHandler;
    private Function<ServerLevel, TaskGroup> groups = FarmsTasks::group;
    private Function<MediumTier, MixerNumbers> numbers = FarmsServerConfig::mixerNumbers;
    private Supplier<MixerNumbers> gelNumbers = FarmsServerConfig::mixerGelNumbers;
    /** The lab network whose lab tubes touch the mixer; it powers the mixer from the lab hub. */
    private @Nullable LabNetwork lab;

    public MixerBlockEntity(BlockPos pos, BlockState state) {
        super(FarmsContent.MIXER_ENTITY.get(), pos, state);
        long capacity = FarmsServerConfig.mixerTankCapacity();
        water = FluidTank.create(capacity, key -> key.fluid().is(MixerRecipes.WATER), this::waterChanged);
        medium = FluidTank.create(capacity,
                key -> key.fluid().is(NutrientTags.MEDIA) || key.fluid().is(NutrientTags.GEL), this::mediumChanged);
        process = MachineProcess.builder(MixerRecipes.TYPE).items(slots, INPUT, 1).inputTank(water).outputTank(medium)
                .energy(energy).tasks(level -> groups.apply(level))
                .recipeAdjuster(recipe -> MixerRecipes.adjust(recipe, numbers, gelNumbers)).onChange(this::setChanged)
                .build();
    }

    /**
     * Runs the process in {@code groups}' group of the level instead of Farms' (and restarts it there): a test counts
     * this mixer's runs alone.
     */
    @VisibleForTesting
    public void useTasks(Function<ServerLevel, TaskGroup> groups) {
        this.groups = groups;
        if (level instanceof ServerLevel server && process.started()) {
            process.stop();
            process.start(server, worldPosition);
        }
    }

    /**
     * Reads the mixer's numbers from {@code numbers} instead of the server config, from the next recipe lookup on: a
     * test changes them without a config file.
     */
    @VisibleForTesting
    public void useNumbers(Function<MediumTier, MixerNumbers> numbers) {
        this.numbers = numbers;
    }

    /** Reads the gel recipe's numbers from {@code numbers} instead of the server config, like {@link #useNumbers}. */
    @VisibleForTesting
    public void useGelNumbers(Supplier<MixerNumbers> numbers) {
        this.gelNumbers = numbers;
    }

    /** Whether some mixer recipe of this level takes {@code stack}'s item as its item input. */
    private boolean isIngredient(ItemStack stack) {
        return level != null && MixerRecipes.takes(level.getRecipeManager(), stack);
    }

    /** The input slot. */
    public ItemSlots slots() {
        return slots;
    }

    /** The water tank. */
    public FluidTank water() {
        return water;
    }

    /** The medium tank. */
    public FluidTank medium() {
        return medium;
    }

    /** The working loop, for the screen and tests. */
    public MachineProcess process() {
        return process;
    }

    /** The consumer endpoint Lib's energy networks power the mixer through. */
    public EnergyEndpoint energy() {
        return energy;
    }

    /** The two tanks as one fluid handler: water in, medium out. */
    public MixerFluidHandler fluidHandler() {
        MixerFluidHandler handler = fluidHandler;
        if (handler == null) {
            handler = new MixerFluidHandler(HubHandlers.fluids(water), HubHandlers.fluids(medium));
            fluidHandler = handler;
        }
        return handler;
    }

    /** The lab network the mixer is powered by, or empty while no lab tube touches it. */
    public Optional<LabNetwork> lab() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? Optional.empty() : Optional.of(current);
    }

    /**
     * {@code network} found the mixer beside its tubes ({@code joined}) or no longer does: the mixer's consumer joins
     * or leaves the lab's energy network. Called by the lab only.
     */
    public void setLab(LabNetwork network, boolean joined) {
        if (joined) {
            if (lab != network) {
                lab = network;
                energy.network().ifPresent(old -> old.remove(energy));
                network.energy().add(energy);
            }
        } else if (lab == network) {
            lab = null;
            energy.network().ifPresent(old -> old.remove(energy));
        }
    }

    @SuppressWarnings("NullAway") // the slots call back only after construction
    private void slotChanged(int slot) {
        setChanged();
        process.slotChanged(slot);
    }

    @SuppressWarnings("NullAway") // see slotChanged
    private void waterChanged() {
        setChanged();
        process.tankChanged(water);
    }

    @SuppressWarnings("NullAway") // see slotChanged
    private void mediumChanged() {
        setChanged();
        process.tankChanged(medium);
    }

    /** Whether the mixer holds nothing worth keeping on its dropped item. */
    public boolean isPristine() {
        return slots.stack(INPUT).isEmpty() && !slots.unknown(INPUT) && slots.overflow().isEmpty()
                && water.amount() == 0 && !water.unknown() && medium.amount() == 0 && !medium.unknown()
                && process.progress() == 0;
    }

    /** The mixer's item with what it holds, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /** Puts what the mixer holds on {@code stack} (its block entity data); nothing for a pristine mixer. */
    public void writeContents(ItemStack stack, HolderLookup.Provider registries) {
        if (!isPristine()) {
            stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), saveCustomOnly(registries)));
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            process.start(server, worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        process.stop();
        lab = null;
        energy.network().ifPresent(network -> network.remove(energy));
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        process.stop();
        super.onChunkUnloaded();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), portRegistries, tag);
        super.saveAdditional(tag, portRegistries);
        slots.save(SaveViews.output(out.child("items")));
        water.save(SaveViews.output(out.child("water")));
        medium.save(SaveViews.output(out.child("medium")));
        process.save(SaveViews.output(out.child("process")));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueInput in = TagValueInput.create(PortSaving.reporter(this), portRegistries, tag);
        super.loadAdditional(tag, portRegistries);
        in.child("items").map(SaveViews::input).ifPresent(slots::load);
        in.child("water").map(SaveViews::input).ifPresent(water::load);
        in.child("medium").map(SaveViews::input).ifPresent(medium::load);
        in.child("process").map(SaveViews::input).ifPresent(process::load);
    }
}
