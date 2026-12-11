package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.harvest.Harvest;
import dev.silencebound.maxtech.farms.harvest.Harvests;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.LabPass;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.specimen.Plants;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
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
public final class SoilTrayBlockEntity extends RackPlot<SoilRackControllerBlockEntity> {
    private static final String PLANT = "plant";
    private static final String SAPLING = "sapling";
    private static final String MODE = "mode";
    private static final String CYCLE = "cycle";
    private static final String PHASE = "phase";

    private @Nullable Harvest harvest;
    private int harvestGeneration = -1;
    private MediumTier tier = MediumTier.BASIC;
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

    @Override
    protected boolean acceptsSpecimen(ItemStack stack) {
        return accepts(stack);
    }

    @Override
    protected @Nullable SoilRackControllerBlockEntity asController(@Nullable BlockEntity entity) {
        return entity instanceof SoilRackControllerBlockEntity controller ? controller : null;
    }

    @Override
    protected void forgetPlant() {
        harvest = null;
        harvestGeneration = -1;
    }

    /** A new plant's harvest is found now (a sapling's trees may grow in scratch levels), not in the lab's pass. */
    @Override
    protected void plantChangedIn(ServerLevel level) {
        harvest(level);
    }

    @Override
    protected EnumProperty<PlotLamp> lampProperty() {
        return SoilTrayBlock.LAMP;
    }

    /** Whether the plant is a sapling, whose cycle yields one tree. */
    public boolean isSapling() {
        Specimen data = SpecimenItem.data(plantSpecimen());
        return data != null && data.kind() == SpecimenKind.SAPLING;
    }

    /** The specimen's plant block; air without a specimen or for an id no block has. */
    public Block plant() {
        Specimen data = SpecimenItem.data(plantSpecimen());
        return data == null ? Blocks.AIR : BuiltInRegistries.BLOCK.get(data.target());
    }

    /**
     * What one cycle yields, from {@link Harvests} and kept while its generation stays; null without a specimen.
     * Allocates only when the specimen or the datapacks changed.
     */
    public @Nullable Harvest harvest(ServerLevel at) {
        Specimen data = SpecimenItem.data(plantSpecimen());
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

    @Override
    public boolean readyToRoll(LabPass pass) {
        SoilRackControllerBlockEntity current = rack();
        if (current == null || !hasPlant() || bridgeHold().held() || !current.ensureFormed() || rack() == null) {
            return false;
        }
        Harvest known = harvest(pass.level());
        if (known == null || !known.supported()) {
            return false;
        }
        current.refreshResearch(pass.level());
        return !current.isMediumLocked(tier);
    }

    /**
     * Shows the plot's state: the lamp ({@link SoilTrayBlock#LAMP}, a block state, so it costs nothing to draw) and
     * what the plant renderer draws, sent to clients only when either changed. The lab calls it when its state or this
     * plot's cycle changes, and the tray when its plant, rack or lab changes, so an idle plot does nothing.
     */
    @Override
    public void refreshLook() {
        ServerLevel server = lookLevel();
        if (server == null) {
            return;
        }
        PlotStatus status = PlotStatus.of(this);
        PlotLamp lamp = PlotLamp.of(status);
        Specimen data = SpecimenItem.data(plantSpecimen());
        ResourceLocation plant = data == null ? null : data.target();
        int mode = status == PlotStatus.PAUSED
                ? PlotGrowth.FULL
                : status.isRunning() ? PlotGrowth.GROWING : PlotGrowth.YOUNG;
        int cycle = 0;
        long phase = -1;
        if (mode == PlotGrowth.GROWING && nextRoll() >= 0) {
            cycle = cycleTicks(isBoosting(), FarmsServerConfig.limitsMinCycleTicks());
            phase = Math.floorMod(nextRoll(), cycle);
        }
        boolean sapling = data != null && data.kind() == SpecimenKind.SAPLING;
        boolean sent = !Objects.equals(plant, shownPlant) || sapling != shownSapling || mode != shownMode
                || cycle != shownCycle || phase != shownPhase;
        SoilRackControllerBlockEntity owner = rack();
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
        // A lamp change's block update carries this block entity's update tag too.
        showLamp(server, lamp, sent);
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
        return cycleTicks(isBoosting(), pass.floorTicks());
    }

    /** One cycle in ticks, boosted or not, at least {@code floorTicks}. */
    public int cycleTicks(boolean boosted, int floorTicks) {
        SoilRackControllerBlockEntity current = rack();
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
        SoilRackControllerBlockEntity current = rack();
        return current == null ? 1 : current.kills();
    }

    @Override
    public boolean quote(LabPass pass) {
        MediumTier medium = pass.medium();
        if (medium == null || medium.compareTo(tier) < 0) {
            return false;
        }
        pass.quote(nutrient(isBoosting(), pass.boostNutrientPercent(), pass.strengthPercentAt10()),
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
        int rolls = pass.gainRolls(CycleNumbers.scaledKills(kills(), pass.baseYield(), pass.random()), gain());
        double lucky = pass.lucky(traits());
        rolling = pass;
        try {
            for (int i = 0; i < rolls; i++) {
                known.roll(pass.level(), worldPosition, pass.random(), lucky, collect);
            }
        } finally {
            rolling = null;
        }
        // The specimen's target is the plant, so nothing is looked up or allocated here.
        SoilRackControllerBlockEntity current = rack();
        Specimen data = SpecimenItem.data(plantSpecimen());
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
}
