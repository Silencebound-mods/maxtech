package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgrades;
import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeSlots;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;

/**
 * The soil rack's controller (FM5 item 3a; owner 2026-12-09, open choice 8a): every rack has exactly one, and a tray
 * plus a controller is the smallest rack. It holds what the rack's plots share: four upgrade slots (speed and batch
 * cards), the rate ({@link RateMode}) and the owner whose team's research applies; a rack gets no yield bonus (9a). It
 * never ticks. Beside a lab tube it is the rack's one connection: the lab asks it for its plots
 * ({@link #collectPlots}), each a {@link LabSpecimen} the lab's pass rolls on its own cycle.
 * <p>
 * The rack's members are found by a bounded walk over block states ({@link RackScan}) and kept here and on each tray
 * ({@link SoilTrayBlockEntity#rack()}) until an event marks them stale ({@link #markRackDirty}): a rack block placed or
 * broken next to the rack, a tray or this block loading or unloading, or a config change. The walk runs the next time
 * someone asks (the lab's look at its tubes, a plot's pass, the status), never per tick; marking the rack stale has the
 * tubes beside the controller look again, so the lab takes the new plots.
 * <p>
 * Research is the Crops tab's ({@code crop_*} gates), checked for the placing player's team: an unresearched card
 * counts nothing, an unresearched rate runs Normal, and a plant of an unresearched medium tier idles its plot. The
 * block drops itself with its cards and rate, never with its owner. Server thread only.
 */
public final class SoilRackControllerBlockEntity extends RackController<SoilTrayBlockEntity> {
    /** Upgrade slots per rack, as on a mineral vat. */
    public static final int UPGRADES = 4;
    /** The upgrade slots: speed and batch cards. */
    public static final UpgradeSlots.Spec UPGRADE_SLOTS = UpgradeSlots.spec(UPGRADES).accept(VatUpgrades.SPEED)
            .accept(VatUpgrades.BATCH).reloadsWith(FarmsServerConfig::generation).build();
    /** The catalyst slot, the first booster slot ({@link Boosters}) the rack's plots share. */
    public static final int CATALYST = UPGRADES;
    /** All slots. */
    public static final int SIZE = CATALYST + Boosters.COUNT;
    /** The slots' shape: upgrades, boosters. */
    public static final ItemSlots.Builder SHAPE = Boosters
            .shape(ItemSlots.builder(SIZE).input(0, UPGRADES, UPGRADE_SLOTS::accepts).limit(0, UPGRADES, 1), CATALYST);
    /** The Crops tab's gates. */
    private static final RackGates GATES = new RackGates(FarmsGates.CROP_RATE_BOOST, FarmsGates.CROP_RATE_AUTO,
            FarmsGates.CROP_ENRICHED, FarmsGates.CROP_ADVANCED, FarmsGates::ofCropCard);
    private static final String DISPLAY = "display";
    /** Default name of a new zone, before its number. */
    public static final String ZONE_NAME_KEY = "gui.maxtech_farms.soil_rack.zone.default_name";
    private static final String STATUS_KEY = "gui.maxtech_farms.soil_rack.status.";

    private final RackLook<RackPanel> look = new RackLook<>(RackPanel.EMPTY, RackPanel::read);

    public SoilRackControllerBlockEntity(BlockPos pos, BlockState state) {
        super(SoilRackContent.CONTROLLER_ENTITY.get(), pos, state, SHAPE, UPGRADE_SLOTS, UPGRADES, GATES, 0,
                SoilTrayBlockEntity::accepts);
    }

    @Override
    protected RackScan.Cells cells(ServerLevel level) {
        return SoilRacks.cells(level);
    }

    @Override
    protected int maxPlots() {
        return FarmsServerConfig.cropsMaxPlotsPerRack();
    }

    @Override
    protected int maxLayers() {
        return FarmsServerConfig.cropsMaxLayersPerRack();
    }

    @Override
    protected int maxAisle() {
        return FarmsServerConfig.cropsMaxAisleWidth();
    }

    @Override
    protected int maxZones() {
        return FarmsServerConfig.cropsMaxZonesPerRack();
    }

    @Override
    protected String zoneNameKey() {
        return ZONE_NAME_KEY;
    }

    @Override
    protected String statusKeyPrefix() {
        return STATUS_KEY;
    }

    @Override
    protected @Nullable SoilTrayBlockEntity asPlot(@Nullable BlockEntity entity) {
        return entity instanceof SoilTrayBlockEntity tray ? tray : null;
    }

    @Override
    protected void attach(SoilTrayBlockEntity plot, boolean joined) {
        plot.setRack(joined ? this : null);
    }

    @Override
    protected EnumProperty<PlotLamp> lampProperty() {
        return SoilRackControllerBlock.LAMP;
    }

    // ---- hologram

    /** The hologram's settings: panels on or off, when they light, which side the summary stands on. */
    public MachineDisplay display() {
        return look.display();
    }

    /** Sets the hologram's settings and sends them to clients. Server thread. */
    public void setDisplay(MachineDisplay value) {
        if (look.setDisplay(value)) {
            setChanged();
            sendUpdate();
        }
    }

    /** The side the summary panel's side counts from: the one that faced the player who placed the controller. */
    public Direction front() {
        return look.front();
    }

    /** Takes {@code facing} (horizontal) as the front, when placed. Server thread. */
    void placedFacing(Direction facing) {
        if (look.setFront(facing)) {
            sendUpdate();
        }
    }

    /**
     * What the rack shows may have changed (a plot's state, the plots themselves, the cards): one refresh runs on the
     * next tick, however many calls come before it. Nothing is made or sent until then, and nothing runs while the rack
     * stands still.
     */
    @Override
    public void hologramChanged() {
        if (look.pending() || !isLive() || !(level instanceof ServerLevel server)) {
            return;
        }
        look.setPending(true);
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    /** Makes the panel again and sends it to clients if it differs from the last one sent; the scheduled tick's. */
    public void refreshHologram() {
        look.setPending(false);
        if (!isLive() || !(level instanceof ServerLevel)) {
            return;
        }
        look.panelBuilt();
        RackPanel panel = RackPanel.of(this);
        if (!panel.equals(look.serverPanel())) {
            look.markSent(panel, true);
            sendUpdate();
        }
    }

    private void sendUpdate() {
        Level at = level;
        if (at instanceof ServerLevel && !isRemoved()) {
            at.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The hologram's state: settings, front, the last panel sent or received, the renderer's data. */
    public RackLook<RackPanel> look() {
        return look;
    }

    /** What a client draws: the panel as last received. */
    public RackPanel shownPanel() {
        return look.shown();
    }

    /** The settings, the front and the panel only; the rack's cards and cycles stay on the server. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        RackPanel panel = look.serverPanel();
        if (level instanceof ServerLevel && isLive()) {
            // A new tracker gets the panel as it is now; later changes are measured from it.
            panel = RackPanel.of(this);
            look.markSent(panel, false);
        }
        look.write(tag, panel);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        look.read(tag);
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
    protected void leave() {
        super.leave();
        look.setPending(false);
    }

    /** Whether the controller holds nothing worth keeping on its dropped item: no cards, the Normal rate, no zones. */
    @Override
    public boolean isPristine() {
        return super.isPristine() && look.display().equals(RackLook.DEFAULT_DISPLAY);
    }

    @Override
    protected void saveContents(ValueOutput out, CompoundTag tag, HolderLookup.Provider registries) {
        super.saveContents(out, tag, registries);
        if (!look.display().equals(RackLook.DEFAULT_DISPLAY)) {
            out.store(DISPLAY, MachineDisplay.CODEC, look.display());
        }
    }

    @Override
    protected void loadContents(ValueInput in, CompoundTag tag, HolderLookup.Provider registries) {
        look.setDisplay(in.read(DISPLAY, MachineDisplay.CODEC).orElse(RackLook.DEFAULT_DISPLAY));
    }
}
