package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.breeding.BreedingParent;
import dev.silencebound.maxtech.farms.breeding.BridgeHold;
import dev.silencebound.maxtech.farms.breeding.GeneBridges;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.lab.TraitRuns;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * What the plots of the lab's rack-style multiblocks share (FM5 item 3a, generalised in FM6 item 3a): a soil tray
 * ({@link SoilTrayBlockEntity}) or a stall. A plot holds one specimen of its own and never ticks or does work itself:
 * while its rack is formed ({@link RackController}) the rack's lab takes it as a {@link LabSpecimen} through the
 * controller's tube, and the lab's one batched pass rolls it on its own cycle. It grows its own specimen, else its
 * zone's ({@link RackZones}), at its own, its zone's or the rack's rate.
 * <p>
 * The plot keeps its specimen, its cycle and its place in the lab's order and drops with the specimen; the rack's
 * settings live on the controller. It remembers the controller it last formed with, so loading its chunk has that
 * controller look at its rack again. Server thread only.
 *
 * @param <C>
 *            the kind's controller
 */
public abstract class RackPlot<C extends RackController<?>> extends BlockEntity implements LabSpecimen {
    private static final String SPECIMEN = "specimen";
    private static final String NEXT_ROLL = "next_roll";
    private static final String BOOSTING = "boosting";
    private static final String PLACED_AT = "placed_at";
    private static final String CONTROLLER = "controller";

    private ItemStack specimen = ItemStack.EMPTY;
    /** What the plot holds: its own specimen, else its zone's ({@link RackZones}); kept by {@link #resolvePlant}. */
    private ItemStack plant = ItemStack.EMPTY;
    /** The rate the player set for the plot, its own or its zone's or the rack's; kept by {@link #resolvePlant}. */
    private RateMode chosenRate = RateMode.NORMAL;
    /** False after a load until a rack gives the plot its specimen again; that first look keeps the saved cycle. */
    private boolean plantResolved = true;
    private long nextRoll = -1;
    private long placedAt = -1;
    private boolean boosting;
    /** The controller the plot last formed a rack with, for its chunk load; null for none. */
    private @Nullable BlockPos lastController;
    /** The formed rack's controller, set by it; null while the plot is in no formed rack. */
    private @Nullable C rack;
    private @Nullable LabNetwork lab;
    private boolean alive = true;
    private boolean numbersKnown;
    private int stability;
    private int growth = Specimen.MIN_VALUE;
    private int strength = Specimen.MIN_VALUE;
    private int gain = Specimen.MIN_VALUE;
    /** The specimen's traits as a mask of their bits. */
    private int traits;
    private final TraitRuns traitRuns = new TraitRuns(this::setChanged);
    private final BridgeHold bridgeHold = new BridgeHold();
    private final BreedingParent breedingParent = new Parent();

    protected RackPlot(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    // ---- what the kind gives

    /** Whether {@code stack} can go into this kind of plot. */
    protected abstract boolean acceptsSpecimen(ItemStack stack);

    /**
     * Whether a specimen this plot already has is kept when set programmatically or loaded: by default what it accepts;
     * a kind that refuses by size overrides it, so a saved specimen is never lost.
     */
    protected boolean keepsSpecimen(ItemStack stack) {
        return acceptsSpecimen(stack);
    }

    /** {@code entity} as this kind's controller, or null; for a chunk load. */
    protected abstract @Nullable C asController(@Nullable BlockEntity entity);

    /**
     * The specimen changed, or a load set it: forget what was derived from it (yields, tiers). Called before the lab is
     * told.
     */
    protected abstract void forgetPlant();

    /** The specimen changed in a running level: look up what it needs now rather than in the lab's pass. */
    protected void plantChangedIn(ServerLevel level) {
    }

    /** The plot block's lamp property, on its block entity's half. */
    protected abstract EnumProperty<PlotLamp> lampProperty();

    // ---- specimen

    /**
     * The plot's own specimen, possibly empty; read only. In a zone it is the plot's exception: it wins over the zone's
     * specimen.
     */
    public ItemStack specimen() {
        return specimen;
    }

    /** What the plot holds: its own specimen, else its zone's; possibly empty, read only. */
    public ItemStack plantSpecimen() {
        return plant;
    }

    /** Whether the plot holds something: its own specimen or its zone's. */
    public boolean hasPlant() {
        return !plant.isEmpty();
    }

    /** Whether this plot takes {@code stack} as its own specimen now (for a stall, its size allows the animal). */
    public boolean takes(ItemStack stack) {
        return acceptsSpecimen(stack);
    }

    /** Puts one of {@code stack} in when the plot has no specimen of its own; returns whether it went in. */
    public boolean insert(ItemStack stack) {
        if (!specimen.isEmpty() || !acceptsSpecimen(stack)) {
            return false;
        }
        setSpecimen(stack);
        return true;
    }

    /** Takes the specimen out; empty when there is none. */
    public ItemStack take() {
        ItemStack taken = specimen.copy();
        if (!taken.isEmpty()) {
            setSpecimen(ItemStack.EMPTY);
        }
        return taken;
    }

    /**
     * Replaces the specimen (one the plot accepts, or empty); for the block, the screen and GameTests. A new specimen
     * starts a fresh cycle.
     */
    public void setSpecimen(ItemStack stack) {
        specimen = stack.isEmpty() || !keepsSpecimen(stack) ? ItemStack.EMPTY : stack.copyWithCount(1);
        setChanged();
        C current = rack;
        plantChanged(current == null ? specimen : current.plantOf(this));
    }

    /**
     * Looks again at what the plot holds and at which rate, after it joined a rack or its own specimen, its zone, its
     * zone's specimen or a rate changed; called by the controller on those events only. A different specimen starts a
     * fresh cycle, except on the first look after a load. Out of a rack the plot keeps what it last held.
     */
    void resolvePlant() {
        C current = rack;
        if (current == null) {
            return;
        }
        chosenRate = current.chosenRateOf(this);
        ItemStack next = current.plantOf(this);
        if (!plantResolved) {
            plantResolved = true;
            plant = next.isEmpty() ? ItemStack.EMPTY : next.copyWithCount(1);
            numbersKnown = false;
            forgetPlant();
            return;
        }
        if (!ItemStack.isSameItemSameComponents(next, plant)) {
            plantChanged(next);
        }
    }

    private void plantChanged(ItemStack next) {
        plant = next.isEmpty() ? ItemStack.EMPTY : next.copyWithCount(1);
        nextRoll = -1;
        traitRuns.reset();
        numbersKnown = false;
        forgetPlant();
        setChanged();
        if (level instanceof ServerLevel server && hasPlant()) {
            plantChangedIn(server);
        }
        refreshLook();
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
        wakeBridges();
    }

    /**
     * The rate the player set for the plot (its own, its zone's or the rack's), or the pack's locked rate; before
     * research.
     */
    public RateMode setRate() {
        RateMode locked = FarmsServerConfig.ratesLockedMode().mode();
        return locked != null ? locked : chosenRate;
    }

    /** The rate the plot runs at: {@link #setRate()}, or Normal while its research is missing. */
    public RateMode rateMode() {
        C current = rack;
        return current == null ? RateMode.NORMAL : current.runRate(setRate());
    }

    // ---- rack

    /** The formed rack's controller, or null while the plot is in none. */
    public @Nullable C rack() {
        return rack;
    }

    /** Joins the formed rack of {@code controller}, or leaves it ({@code null}); called by the controller only. */
    // The same controller block entity or another; identity is the point.
    @SuppressWarnings("ReferenceEquality")
    public void setRack(@Nullable C controller) {
        if (controller == rack) {
            return;
        }
        rack = controller;
        if (controller != null && !controller.getBlockPos().equals(lastController)) {
            lastController = controller.getBlockPos();
            setChanged();
        }
        resolvePlant();
        refreshLook();
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
        // A bridge cell breeds only from plots of its own formed rack.
        wakeBridges();
    }

    // ---- breeding

    /**
     * The plot as a Gene Bridge cell's parent (FM7 item 4): what it holds (its own specimen, else its zone's), alive
     * while in a formed rack. One object per plot.
     */
    public BreedingParent breedingParent() {
        return breedingParent;
    }

    /** The plot's hold, which a bridge cell takes while it breeds from it: the plot pauses. */
    public BridgeHold bridgeHold() {
        return bridgeHold;
    }

    /**
     * Wakes the Gene Bridges on the faces of the plot's floor blocks: one may wait for this plot's specimen, hold or
     * rack. By default the plot's own block; a kind whose floor is wider overrides it.
     */
    protected void wakeBridges() {
        if (level instanceof ServerLevel server && isLoadedPlot()) {
            GeneBridges.parentChanged(server, worldPosition);
        }
    }

    /** The plot as a breeding parent; see {@link #breedingParent()}. */
    private final class Parent implements BreedingParent {
        @Override
        public ItemStack specimen() {
            return plant;
        }

        @Override
        public boolean isAlive() {
            return RackPlot.this.isAlive();
        }

        @Override
        public BridgeHold bridgeHold() {
            return bridgeHold;
        }

        @Override
        public void bridgeHoldChanged() {
            refreshLook();
            LabNetwork current = lab;
            if (current != null && current.isAlive()) {
                current.vatChanged();
            }
            // A bridge waiting for this plot (another bridge held it) looks again.
            wakeBridges();
        }
    }

    // ---- lab

    @Override
    public boolean isPlot() {
        return true;
    }

    @Override
    public boolean isAlive() {
        return alive && !isRemoved() && rack != null;
    }

    /** Whether the plot is loaded and not removed, in a rack or not. */
    protected boolean isLoadedPlot() {
        return alive && !isRemoved();
    }

    @Override
    public long placedAt() {
        return placedAt;
    }

    /** Sets the place in the lab's order, as if first loaded at {@code gameTime}; GameTests only. */
    @VisibleForTesting
    public void setPlacedAt(long gameTime) {
        placedAt = gameTime;
        setChanged();
    }

    @Override
    public long anchorPos() {
        return worldPosition.asLong();
    }

    @Override
    public boolean isFreeFor(LabNetwork network) {
        LabNetwork current = lab;
        return current == null || current == network || !current.isAlive();
    }

    @Override
    public void setLab(LabNetwork network, boolean joined) {
        if (joined) {
            lab = network;
        } else if (lab == network) {
            lab = null;
        } else {
            return;
        }
        refreshLook();
    }

    /** The lab the plot belongs to, or empty while none took it. */
    public Optional<LabNetwork> lab() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? Optional.empty() : Optional.of(current);
    }

    /** The lab, or null; for the controller, which has no lab of its own. */
    @Nullable
    LabNetwork labOrNull() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? null : current;
    }

    @Override
    public long nextRoll() {
        return nextRoll;
    }

    @Override
    public void setNextRoll(long gameTime) {
        long value = Math.max(-1, gameTime);
        if (value != nextRoll) {
            nextRoll = value;
            setChanged();
        }
    }

    @Override
    public boolean updateBoost(int fillPercent, int boostAbove, int normalBelow) {
        C current = rack;
        boolean next = current != null
                && current.runRate(setRate()).boosts(boosting, fillPercent, boostAbove, normalBelow);
        if (next != boosting) {
            boosting = next;
            setChanged();
        }
        return boosting;
    }

    /** Whether the cycles run boosted, as the lab's last pass decided. */
    public boolean isBoosting() {
        return boosting;
    }

    /**
     * Sets the lamp in the block state to {@code lamp} when it changed, which also carries this block entity's update
     * tag to clients; else sends the update when {@code sent}. The controller's lamp follows. Server thread.
     */
    protected void showLamp(ServerLevel server, PlotLamp lamp, boolean sent) {
        BlockState state = getBlockState();
        EnumProperty<PlotLamp> property = lampProperty();
        PlotLamp before = state.getValue(property);
        if (lamp != before) {
            server.setBlock(worldPosition, state.setValue(property, lamp), Block.UPDATE_CLIENTS);
            C current = rack;
            if (current != null) {
                current.plotLampChanged(before, lamp);
            }
        } else if (sent) {
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    /** Whether the look may be written now: a live plot in a loaded chunk of a server level. */
    protected @Nullable ServerLevel lookLevel() {
        return level instanceof ServerLevel server && !isRemoved() && alive
                && Racks.isChunkLoaded(server, worldPosition) ? server : null;
    }

    /** The lamp the plot shows, from its block state. */
    public PlotLamp lamp() {
        return getBlockState().getValue(lampProperty());
    }

    // ---- numbers

    /** The specimen's stability, 0 without one. */
    public int stability() {
        readNumbers();
        return stability;
    }

    /** The specimen's Growth, {@link Specimen#MIN_VALUE} without one. */
    public int growth() {
        readNumbers();
        return growth;
    }

    /** The specimen's Strength, {@link Specimen#MIN_VALUE} without one. */
    public int strength() {
        readNumbers();
        return strength;
    }

    /** The specimen's Gain, {@link Specimen#MIN_VALUE} without one. */
    public int gain() {
        readNumbers();
        return gain;
    }

    @Override
    public int traits() {
        readNumbers();
        return traits;
    }

    @Override
    public TraitRuns traitRuns() {
        return traitRuns;
    }

    private void readNumbers() {
        if (numbersKnown) {
            return;
        }
        numbersKnown = true;
        Specimen data = SpecimenItem.data(plant);
        stability = data == null ? 0 : data.stability();
        growth = data == null ? Specimen.MIN_VALUE : data.growth();
        strength = data == null ? Specimen.MIN_VALUE : data.strength();
        gain = data == null ? Specimen.MIN_VALUE : data.gain();
        traits = data == null ? 0 : data.traitMask();
    }

    // ---- life cycle

    @Override
    public void onLoad() {
        super.onLoad();
        alive = true;
        if (level instanceof ServerLevel server) {
            if (placedAt < 0) {
                placedAt = server.getGameTime();
                setChanged();
            }
            // A bridge cell whose plot loads later finds it.
            wakeBridges();
            BlockPos last = lastController;
            // A plot whose chunk loads after its controller's has the controller look again.
            if (last != null && server.isLoaded(last)) {
                C controller = asController(server.getBlockEntity(last));
                if (controller != null) {
                    controller.markRackDirty();
                }
            }
        }
    }

    @Override
    public void setRemoved() {
        leave();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        leave();
        super.onChunkUnloaded();
    }

    /** The plot is gone or unloading: its rack looks again, so it no longer counts this plot. */
    private void leave() {
        alive = false;
        C current = rack;
        rack = null;
        if (current != null && !current.isRemoved()) {
            current.markRackDirty();
        }
        LabNetwork network = lab;
        lab = null;
        if (network != null && network.isAlive()) {
            network.vatChanged();
        }
    }

    /** Whether the plot holds nothing worth keeping on its dropped item. */
    public boolean isPristine() {
        return specimen.isEmpty();
    }

    /** The plot's item with its specimen, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /** Puts the specimen on {@code stack} (its block entity data); the cycle and the place in the lab stay behind. */
    public void writeContents(ItemStack stack, HolderLookup.Provider registries) {
        if (isPristine()) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.put(SPECIMEN, specimen.save(registries));
        stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), tag));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!specimen.isEmpty()) {
            tag.put(SPECIMEN, specimen.save(registries));
        }
        if (nextRoll >= 0) {
            tag.putLong(NEXT_ROLL, nextRoll);
        }
        traitRuns.save(tag);
        if (boosting) {
            tag.putBoolean(BOOSTING, true);
        }
        if (placedAt >= 0) {
            tag.putLong(PLACED_AT, placedAt);
        }
        BlockPos last = lastController;
        if (last != null) {
            tag.putLong(CONTROLLER, last.asLong());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ItemStack loaded = tag.contains(SPECIMEN)
                ? ItemStack.parseOptional(registries, tag.getCompound(SPECIMEN))
                : ItemStack.EMPTY;
        specimen = keepsSpecimen(loaded) ? loaded.copyWithCount(1) : ItemStack.EMPTY;
        // A zone's specimen comes back when the controller takes the plot into its rack.
        plant = specimen;
        plantResolved = false;
        nextRoll = tag.contains(NEXT_ROLL) ? tag.getLong(NEXT_ROLL) : -1;
        traitRuns.load(tag);
        boosting = tag.getBoolean(BOOSTING);
        if (tag.contains(PLACED_AT)) {
            placedAt = tag.getLong(PLACED_AT);
        }
        lastController = tag.contains(CONTROLLER) ? BlockPos.of(tag.getLong(CONTROLLER)) : null;
        numbersKnown = false;
        forgetPlant();
    }
}
