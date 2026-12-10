package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.harvest.Harvest;
import dev.silencebound.maxtech.farms.harvest.Harvests;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabPass;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.specimen.Plants;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * One plot of a soil rack (Farms PRD 5.3, FM5 item 3a): a soil tray holding one crop or sapling specimen. It never
 * ticks and does no work itself: while its rack is formed ({@link SoilRackControllerBlockEntity}) the rack's lab takes
 * it as a {@link LabSpecimen} through the controller's tube, and the lab's one batched pass rolls it on its own cycle
 * ({@code crops.cropCycleTicks} or {@code crops.treeCycleTicks}, by the controller's rate and speed cards and the
 * specimen's Growth). A paid cycle that succeeds yields the plant's harvest ({@link Harvests}, FM5 item 2) once per
 * roll of the controller's batch cards, straight into the hub's output as stacks, and credits the rack owner's team on
 * the Crops tab ({@link dev.silencebound.maxtech.farms.research.CultureCredit}). The plant grows in the hub's medium of
 * at least its tier ({@link Plants#mediumOf}: Overworld basic, Nether enriched, End advanced); in a lower one, or
 * without the Crops tab's research for that tier, the plot idles and pays nothing ({@link PlotStatus}).
 * <p>
 * The tray keeps its specimen, its cycle and its place in the lab's order and drops with the specimen; the rack's
 * settings live on the controller. It remembers the controller it last formed with, so loading its chunk has that
 * controller look at its rack again. Server thread only.
 */
public final class SoilTrayBlockEntity extends BlockEntity implements LabSpecimen {
    private static final String SPECIMEN = "specimen";
    private static final String NEXT_ROLL = "next_roll";
    private static final String BOOSTING = "boosting";
    private static final String PLACED_AT = "placed_at";
    private static final String CONTROLLER = "controller";
    private static final String PLANT = "plant";
    private static final String SAPLING = "sapling";
    private static final String MODE = "mode";
    private static final String CYCLE = "cycle";
    private static final String PHASE = "phase";

    private ItemStack specimen = ItemStack.EMPTY;
    /** What the plot grows: its own specimen, else its zone's ({@link RackZones}); kept by {@link #resolvePlant}. */
    private ItemStack plant = ItemStack.EMPTY;
    /** The rate the player set for the plot, its own or its zone's or the rack's; kept by {@link #resolvePlant}. */
    private RateMode chosenRate = RateMode.NORMAL;
    /** False after a load until a rack gives the plot its plant again; that first look keeps the saved cycle. */
    private boolean plantResolved = true;
    private long nextRoll = -1;
    private long placedAt = -1;
    private boolean boosting;
    /** The controller the tray last formed a rack with, for its chunk load; null for none. */
    private @Nullable BlockPos lastController;
    /** The formed rack's controller, set by it; null while the tray is in no formed rack. */
    private @Nullable SoilRackControllerBlockEntity rack;
    private @Nullable LabNetwork lab;
    private boolean alive = true;
    private @Nullable Harvest harvest;
    private int harvestGeneration = -1;
    private MediumTier tier = MediumTier.BASIC;
    private boolean numbersKnown;
    private int stability;
    private int growth = Specimen.MIN_VALUE;
    private int strength = Specimen.MIN_VALUE;
    /** The pass a success rolls into, while {@link #succeed} runs. */
    private @Nullable LabPass rolling;
    private final Consumer<ItemStack> collect = this::collect;
    /** What clients draw ({@link #refreshLook}): the plant, whether a sapling, how it grows and the cycle's phase. */
    private @Nullable ResourceLocation shownPlant;
    private boolean shownSapling;
    private int shownMode = PlotGrowth.YOUNG;
    private @Nullable PlotStatus shownStatus;
    private int shownCycle;
    private long shownPhase = -1;
    private @Nullable Object renderData;

    public SoilTrayBlockEntity(BlockPos pos, BlockState state) {
        super(SoilRackContent.SOIL_TRAY_ENTITY.get(), pos, state);
    }

    /** Whether {@code stack} can go into a tray: a crop or sapling specimen. */
    public static boolean accepts(ItemStack stack) {
        Specimen data = stack.getItem() instanceof SpecimenItem ? SpecimenItem.data(stack) : null;
        return data != null && (data.kind() == SpecimenKind.CROP || data.kind() == SpecimenKind.SAPLING);
    }

    /**
     * The tray's own specimen, possibly empty; read only. In a zone it is the plot's exception: it wins over the zone's
     * specimen.
     */
    public ItemStack specimen() {
        return specimen;
    }

    /** What the plot grows: its own specimen, else its zone's; possibly empty, read only. */
    public ItemStack plantSpecimen() {
        return plant;
    }

    /** Whether the plot grows something: its own specimen or its zone's. */
    public boolean hasPlant() {
        return !plant.isEmpty();
    }

    /** Whether the plant is a sapling, whose cycle yields one tree. */
    public boolean isSapling() {
        Specimen data = SpecimenItem.data(plant);
        return data != null && data.kind() == SpecimenKind.SAPLING;
    }

    /** Puts one of {@code stack} in when the tray has no specimen of its own; returns whether it went in. */
    public boolean insert(ItemStack stack) {
        if (!specimen.isEmpty() || !accepts(stack)) {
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
     * Replaces the specimen (one crop or sapling specimen, or empty); for the block, the screen and GameTests. A new
     * plant starts a fresh cycle; its harvest is found now (a sapling's trees may grow in scratch levels), not in the
     * lab's pass.
     */
    public void setSpecimen(ItemStack stack) {
        specimen = stack.isEmpty() || !accepts(stack) ? ItemStack.EMPTY : stack.copyWithCount(1);
        setChanged();
        plantChanged(rack == null ? specimen : rack.plantOf(this));
    }

    /**
     * Looks again at what the plot grows and at which rate, after it joined a rack or its own specimen, its zone, its
     * zone's specimen or a rate changed; called by the controller on those events only. A different plant starts a
     * fresh cycle, except on the first look after a load. Out of a rack the plot keeps what it last grew.
     */
    void resolvePlant() {
        SoilRackControllerBlockEntity current = rack;
        if (current == null) {
            return;
        }
        chosenRate = current.chosenRateOf(this);
        ItemStack next = current.plantOf(this);
        if (!plantResolved) {
            plantResolved = true;
            plant = next.isEmpty() ? ItemStack.EMPTY : next.copyWithCount(1);
            harvest = null;
            harvestGeneration = -1;
            numbersKnown = false;
            return;
        }
        if (!ItemStack.isSameItemSameComponents(next, plant)) {
            plantChanged(next);
        }
    }

    private void plantChanged(ItemStack next) {
        plant = next.isEmpty() ? ItemStack.EMPTY : next.copyWithCount(1);
        nextRoll = -1;
        harvest = null;
        harvestGeneration = -1;
        numbersKnown = false;
        setChanged();
        if (level instanceof ServerLevel server && hasPlant()) {
            harvest(server);
        }
        refreshLook();
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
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
        SoilRackControllerBlockEntity current = rack;
        return current == null ? RateMode.NORMAL : current.runRate(setRate());
    }

    /** The specimen's plant block; air without a specimen or for an id no block has. */
    public Block plant() {
        Specimen data = SpecimenItem.data(plant);
        return data == null ? Blocks.AIR : BuiltInRegistries.BLOCK.get(data.target());
    }

    /**
     * What one cycle yields, from {@link Harvests} and kept while its generation stays; null without a specimen.
     * Allocates only when the specimen or the datapacks changed.
     */
    public @Nullable Harvest harvest(ServerLevel at) {
        Specimen data = SpecimenItem.data(plant);
        if (data == null) {
            return null;
        }
        Harvest known = harvest;
        if (known == null || harvestGeneration != Harvests.generation()) {
            known = Harvests.get(at, worldPosition, data.target());
            harvest = known;
            // Read after the call, which moves the generation on a new reload.
            harvestGeneration = Harvests.generation();
            tier = Plants.mediumOf(plant());
        }
        return known;
    }

    /** The medium tier the plant needs, as of the last {@link #harvest} lookup (tags reload with the datapacks). */
    public MediumTier tier() {
        if (level instanceof ServerLevel server) {
            harvest(server);
        }
        return tier;
    }

    /** The status line, for the action bar and the screen: the state, or why a plant yields nothing. */
    public Component statusLine() {
        PlotStatus status = PlotStatus.of(this);
        Harvest known = harvest;
        if (status == PlotStatus.UNSUPPORTED && known != null && known.line().isPresent()) {
            return known.line().get();
        }
        return Component.translatable(status.translationKey());
    }

    // ---- rack

    /** The formed rack's controller, or null while the tray is in none. */
    public @Nullable SoilRackControllerBlockEntity rack() {
        return rack;
    }

    /** Joins the formed rack of {@code controller}, or leaves it ({@code null}); called by the controller only. */
    void setRack(@Nullable SoilRackControllerBlockEntity controller) {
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
    public boolean readyToRoll(LabPass pass) {
        SoilRackControllerBlockEntity current = rack;
        if (current == null || !hasPlant() || !current.ensureFormed() || rack == null) {
            return false;
        }
        Harvest known = harvest(pass.level());
        if (known == null || !known.supported()) {
            return false;
        }
        current.refreshResearch(pass.level());
        return !current.isMediumLocked(tier);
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
        SoilRackControllerBlockEntity current = rack;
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
     * Shows the plot's state: the lamp ({@link SoilTrayBlock#LAMP}, a block state, so it costs nothing to draw) and
     * what the plant renderer draws, sent to clients only when either changed. The lab calls it when its state or this
     * plot's cycle changes, and the tray when its plant, rack or lab changes, so an idle plot does nothing.
     */
    @Override
    public void refreshLook() {
        if (!(level instanceof ServerLevel server) || isRemoved() || !alive
                || !SoilRacks.isChunkLoaded(server, worldPosition)) {
            return;
        }
        PlotStatus status = PlotStatus.of(this);
        PlotLamp lamp = PlotLamp.of(status);
        Specimen data = SpecimenItem.data(plantSpecimen());
        ResourceLocation plant = data == null ? null : data.target();
        int mode = status == PlotStatus.PAUSED
                ? PlotGrowth.FULL
                : status == PlotStatus.RUNNING ? PlotGrowth.GROWING : PlotGrowth.YOUNG;
        int cycle = 0;
        long phase = -1;
        if (mode == PlotGrowth.GROWING && nextRoll >= 0) {
            cycle = cycleTicks(boosting, FarmsServerConfig.limitsMinCycleTicks());
            phase = Math.floorMod(nextRoll, cycle);
        }
        boolean sapling = data != null && data.kind() == SpecimenKind.SAPLING;
        boolean sent = !Objects.equals(plant, shownPlant) || sapling != shownSapling || mode != shownMode
                || cycle != shownCycle || phase != shownPhase;
        SoilRackControllerBlockEntity owner = rack;
        if (owner != null && (sent || status != shownStatus)) {
            // The panel shows the status, the plant, the cycle and the phase: a roll that changes none leaves it be.
            owner.hologramChanged();
        }
        shownStatus = status;
        shownPlant = plant;
        shownSapling = sapling;
        shownMode = mode;
        shownCycle = cycle;
        shownPhase = phase;
        BlockState state = getBlockState();
        PlotLamp before = state.getValue(SoilTrayBlock.LAMP);
        if (lamp != before) {
            // The block update carries this block entity's update tag too.
            server.setBlock(worldPosition, state.setValue(SoilTrayBlock.LAMP, lamp), Block.UPDATE_CLIENTS);
            SoilRackControllerBlockEntity current = rack;
            if (current != null) {
                current.plotLampChanged(before, lamp);
            }
        } else if (sent) {
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    /** The lamp the tray shows, from its block state. */
    public PlotLamp lamp() {
        return getBlockState().getValue(SoilTrayBlock.LAMP);
    }

    /**
     * The plant a client draws, from the last update; null for none. Allocates nothing: the renderer asks each frame.
     */
    public @Nullable ResourceLocation shownPlant() {
        return shownPlant;
    }

    /** What the plant renderer keeps for this tray between frames (client only), or null before the first. */
    public @Nullable Object renderData() {
        return renderData;
    }

    /** Sets what the plant renderer keeps for this tray. */
    public void setRenderData(@Nullable Object data) {
        renderData = data;
    }

    /** Whether the plant a client draws is a sapling. */
    public boolean shownSapling() {
        return shownSapling;
    }

    /** How far the plant a client draws has grown, 0 to 1, at {@code time} (game time plus the partial tick). */
    public float shownProgress(double time) {
        return PlotGrowth.progress(shownMode, shownCycle, shownPhase, time);
    }

    /** What a client draws: the plant, its kind and how it grows; the plot's state stays on the server. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ResourceLocation plant = shownPlant;
        if (plant != null) {
            tag.putString(PLANT, plant.toString());
            tag.putBoolean(SAPLING, shownSapling);
            tag.putByte(MODE, (byte) shownMode);
            tag.putInt(CYCLE, shownCycle);
            tag.putLong(PHASE, shownPhase);
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        shownPlant = tag.contains(PLANT) ? ResourceLocation.tryParse(tag.getString(PLANT)) : null;
        shownSapling = tag.getBoolean(SAPLING);
        shownMode = tag.getByte(MODE);
        shownCycle = tag.getInt(CYCLE);
        shownPhase = tag.contains(PHASE) ? tag.getLong(PHASE) : -1;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** NeoForge's default would run loadAdditional on the update tag; the client's view is read by handleUpdateTag. */
    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet,
            HolderLookup.Provider registries) {
        handleUpdateTag(packet.getTag(), registries);
    }

    @Override
    public int cycleTicks(LabPass pass) {
        return cycleTicks(boosting, pass.floorTicks());
    }

    /** One cycle in ticks, boosted or not, at least {@code floorTicks}. */
    public int cycleTicks(boolean boosted, int floorTicks) {
        SoilRackControllerBlockEntity current = rack;
        int base = isSapling() ? FarmsServerConfig.cropsTreeCycleTicks() : FarmsServerConfig.cropsCropCycleTicks();
        return Math.max(floorTicks,
                CycleNumbers.cycleTicks(base, boosted ? FarmsServerConfig.ratesBoostSpeedPercent() : 100,
                        current == null ? 100 : current.speedPercent(),
                        CycleNumbers.traitPercent(growth(), FarmsServerConfig.traitsGrowthPercentAt10())));
    }

    /** Nutrient in mB of one cycle, boosted or not. */
    public long nutrient(boolean boosted, int boostPercent, int strengthAtTen) {
        return CycleNumbers.cost(FarmsServerConfig.cropsNutrientPerCycle(), kills(), 100, boosted ? boostPercent : 100,
                CycleNumbers.traitPercent(strength(), strengthAtTen));
    }

    /** MU of one cycle; the same boosted or not. */
    public long mu(int strengthAtTen) {
        return CycleNumbers.cost(FarmsServerConfig.cropsMuPerCycle(), kills(), 100, 100,
                CycleNumbers.traitPercent(strength(), strengthAtTen));
    }

    private int kills() {
        SoilRackControllerBlockEntity current = rack;
        return current == null ? 1 : current.kills();
    }

    @Override
    public boolean quote(LabPass pass) {
        MediumTier medium = pass.medium();
        if (medium == null || medium.compareTo(tier) < 0) {
            return false;
        }
        pass.quote(nutrient(boosting, pass.boostNutrientPercent(), pass.strengthPercentAt10()),
                mu(pass.strengthPercentAt10()));
        return true;
    }

    @Override
    public int successChance(LabPass pass) {
        Harvest known = harvest;
        return !hasPlant() || known == null || !known.supported() ? -1 : pass.chanceAt(stability());
    }

    @Override
    public void succeed(LabPass pass) {
        Harvest known = harvest;
        if (known == null) {
            return;
        }
        int rolls = CycleNumbers.scaledKills(kills(), pass.baseYield(), pass.random());
        rolling = pass;
        try {
            for (int i = 0; i < rolls; i++) {
                known.roll(pass.level(), worldPosition, pass.random(), collect);
            }
        } finally {
            rolling = null;
        }
        // The specimen's target is the plant, so nothing is looked up or allocated here.
        SoilRackControllerBlockEntity current = rack;
        Specimen data = SpecimenItem.data(plant);
        if (current != null && data != null) {
            pass.credit().cropCycle(pass.level().getServer(), current.ownerRecord(), data.target(),
                    researchLevel(tier));
        }
    }

    /** The research level of a plant needing {@code medium}: basic 1, enriched 2, advanced 3. */
    static int researchLevel(MediumTier medium) {
        return switch (medium) {
            case BASIC -> 1;
            case ENRICHED -> 2;
            case ADVANCED -> 3;
        };
    }

    private void collect(ItemStack stack) {
        LabPass pass = rolling;
        if (pass != null) {
            pass.drop(stack);
        }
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

    private void readNumbers() {
        if (numbersKnown) {
            return;
        }
        numbersKnown = true;
        Specimen data = SpecimenItem.data(plant);
        stability = data == null ? 0 : data.stability();
        growth = data == null ? Specimen.MIN_VALUE : data.growth();
        strength = data == null ? Specimen.MIN_VALUE : data.strength();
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
            BlockPos last = lastController;
            // A tray whose chunk loads after its controller's has the controller look again.
            if (last != null && server.isLoaded(last)
                    && server.getBlockEntity(last) instanceof SoilRackControllerBlockEntity controller) {
                controller.markRackDirty();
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

    /** The tray is gone or unloading: its rack looks again, so it no longer counts this plot. */
    private void leave() {
        alive = false;
        SoilRackControllerBlockEntity current = rack;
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

    /** Whether the tray holds nothing worth keeping on its dropped item. */
    public boolean isPristine() {
        return specimen.isEmpty();
    }

    /** The tray's item with its specimen, for drops. */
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
        specimen = accepts(loaded) ? loaded.copyWithCount(1) : ItemStack.EMPTY;
        // A zone's plant comes back when the controller takes the tray into its rack.
        plant = specimen;
        plantResolved = false;
        nextRoll = tag.contains(NEXT_ROLL) ? tag.getLong(NEXT_ROLL) : -1;
        boosting = tag.getBoolean(BOOSTING);
        if (tag.contains(PLACED_AT)) {
            placedAt = tag.getLong(PLACED_AT);
        }
        lastController = tag.contains(CONTROLLER) ? BlockPos.of(tag.getLong(CONTROLLER)) : null;
        harvest = null;
        harvestGeneration = -1;
        numbersKnown = false;
    }
}
