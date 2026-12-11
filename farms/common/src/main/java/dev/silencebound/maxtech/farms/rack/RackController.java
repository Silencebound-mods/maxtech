package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.LabMachine;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.RateLock;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.farms.vat.VatUpgrades;
import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.farms.booster.CatalystItem;
import dev.silencebound.maxtech.lib.api.conduit.Conduits;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Waiters;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeKind;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeSlots;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.VisibleForTesting;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * What the controllers of the lab's rack-style multiblocks share (FM5 item 3a, generalised in FM6 item 3a, owner
 * 2026-12-10): the soil rack's ({@link SoilRackControllerBlockEntity}) and the stall row's. Every rack has exactly one
 * controller; it holds what the rack's plots ({@link RackPlot}) share: the upgrade slots (speed and batch cards), the
 * rate ({@link RateMode}), the zones ({@link RackZones}) and the owner whose team's research applies. It never ticks.
 * Beside a lab tube it is the rack's one connection: the lab asks it for its plots ({@link #collectPlots}), each a
 * {@link LabSpecimen} the lab's pass rolls on its own cycle.
 * <p>
 * The rack's members are found by a bounded walk over block states ({@link RackScan}, through the kind's
 * {@link #cells}) and kept here and on each plot ({@link RackPlot#rack()}) until an event marks them stale
 * ({@link #markRackDirty}): a rack block placed or broken next to the rack, a plot or this block loading or unloading,
 * or a config change. The walk runs the next time someone asks (the lab's look at its tubes, a plot's pass, the
 * status), never per tick; marking the rack stale has the tubes beside the controller look again, so the lab takes the
 * new plots.
 * <p>
 * Research is the kind's tab's ({@link RackGates}), checked for the placing player's team: an unresearched card counts
 * nothing, an unresearched rate runs Normal, and a specimen of an unresearched medium tier idles its plot. The block
 * drops itself with its contents and settings, never with its owner. Server thread only.
 *
 * @param <P>
 *            the kind's plot
 */
public abstract class RackController<P extends RackPlot<?>> extends BlockEntity implements Owned {
    private static final String ITEMS = "items";
    private static final String RATE_MODE = "rate_mode";
    private static final String OWNER = "owner";
    private static final String ZONES = "zones";

    private final RackGates gates;
    private final int upgradeCount;
    /** Wanted gates: the cards, the Boost and Auto rates, enriched and advanced specimens, then the kind's own. */
    private final int boostGateIndex;
    private final int autoGateIndex;
    private final int enrichedGateIndex;
    private final int advancedGateIndex;
    private final ItemSlots slots;
    /** The first booster slot: the shape's last {@link Boosters#COUNT} slots are the boosters. */
    private final int boosterFirst;
    private final UpgradeSlots.Spec upgradeSpec;
    private final UpgradeSlots upgrades;
    private RateMode chosenRate = RateMode.NORMAL;
    private OwnerRecord owner = OwnerRecord.UNOWNED;
    private boolean alive = true;

    private boolean dirty = true;
    private int formedGeneration = -1;
    private boolean collecting;
    private boolean forming;
    /** The plots by the lamp they show, kept up to date by {@link #plotLampChanged}. */
    private int running;
    private int full;
    private RackScan.Shape shape = RackScan.none();
    private final ObjectArrayList<P> plots = new ObjectArrayList<>();
    private final Long2ObjectOpenHashMap<P> byOffset = new Long2ObjectOpenHashMap<>();
    private int shapeRevision;
    private final RackZones zones;

    private boolean researchKnown;
    private int researchGeneration;
    private long researchCheckedAt = Long.MIN_VALUE;
    private final FarmsGate.@Nullable Cache[] cardGates;
    private final FarmsGate.Cache boostGate;
    private final FarmsGate.Cache autoGate;
    private final FarmsGate.Cache enrichedGate;
    private final FarmsGate.Cache advancedGate;
    private int lockedCards;
    private boolean boostLocked;
    private boolean autoLocked;
    private boolean enrichedLocked;
    private boolean advancedLocked;
    private boolean gatedTotalsKnown;
    private int gatedGeneration;
    private int gatedSpeed;
    private int gatedKills;
    private final @Nullable Gate[] waitingOn;
    private final @Nullable Gate[] wanted;
    private final Runnable researchWake = this::researchMayHaveChanged;

    /**
     * A controller whose slots have {@code shape}, the first {@code upgradeCount} of them upgrade slots of
     * {@code upgradeSpec} and the last {@link Boosters#COUNT} the booster slots its plots share; research from
     * {@code gates}, with {@code extraGates} more wanted gates the kind fills in {@link #refreshMoreResearch}. Zones
     * take specimens {@code zoneSpecimens} accepts.
     */
    protected RackController(BlockEntityType<?> type, BlockPos pos, BlockState state, ItemSlots.Builder shape,
            UpgradeSlots.Spec upgradeSpec, int upgradeCount, RackGates gates, int extraGates,
            Predicate<ItemStack> zoneSpecimens) {
        super(type, pos, state);
        this.gates = gates;
        this.upgradeCount = upgradeCount;
        this.upgradeSpec = upgradeSpec;
        this.boosterFirst = shape.size() - Boosters.COUNT;
        this.slots = shape.build(this::slotChanged);
        this.upgrades = upgradeSpec.over(slots, 0);
        this.cardGates = new FarmsGate.Cache[upgradeCount];
        this.boostGate = gates.boost().cache();
        this.autoGate = gates.auto().cache();
        this.enrichedGate = gates.enriched().cache();
        this.advancedGate = gates.advanced().cache();
        boostGateIndex = upgradeCount;
        autoGateIndex = upgradeCount + 1;
        enrichedGateIndex = upgradeCount + 2;
        advancedGateIndex = upgradeCount + 3;
        waitingOn = new Gate[upgradeCount + 4 + extraGates];
        wanted = new Gate[upgradeCount + 4 + extraGates];
        zones = new RackZones(new RackZones.Listener() {
            @Override
            public void plotChanged(long offset) {
                P plot = byOffset.get(offset);
                if (plot != null) {
                    plot.resolvePlant();
                }
                zonesChanged();
            }

            @Override
            public void zoneChanged(int zone) {
                for (int i = 0; i < plots.size(); i++) {
                    P plot = plots.get(i);
                    if (zone == RackZones.NONE || zones().zoneOf(offsetOf(plot.getBlockPos())) == zone) {
                        plot.resolvePlant();
                    }
                }
                zonesChanged();
            }
        }, zoneSpecimens);
    }

    // ---- what the kind gives

    /** The kind's cells, read from {@code level}'s block states, for one scan. */
    protected abstract RackScan.Cells cells(ServerLevel level);

    /** Most plots per rack of this kind, from the config. */
    protected abstract int maxPlots();

    /** Most layers per rack of this kind, from the config. */
    protected abstract int maxLayers();

    /** Widest aisle of this kind, from the config. */
    protected abstract int maxAisle();

    /** Whether the controller may stand diagonal to a plot, in an aisle's mouth ({@link RackScan}); off by default. */
    protected boolean joinsDiagonally() {
        return false;
    }

    /** Most zones per rack of this kind, from the config. */
    protected abstract int maxZones();

    /** Lang key of a new zone's default name, before its number. */
    protected abstract String zoneNameKey();

    /** Lang key prefix of the status line, the {@link RackScan.Result} name following. */
    protected abstract String statusKeyPrefix();

    /** {@code entity} as this kind's plot, or null when it is none. */
    protected abstract @Nullable P asPlot(@Nullable BlockEntity entity);

    /** Has {@code plot} join this rack ({@code joined}) or leave it: {@code plot.setRack(this or null)}. */
    protected abstract void attach(P plot, boolean joined);

    /** The controller block's lamp property. */
    protected abstract EnumProperty<PlotLamp> lampProperty();

    /**
     * What the rack shows may have changed; a kind with a hologram refreshes it once, later. Nothing by default.
     */
    public void hologramChanged() {
    }

    // ---- the rack

    /**
     * The rack's members may have changed: the next ask walks the rack again, and the tubes beside the controller look
     * again so the lab takes the plots as they are then. Called on block, load and unload events only.
     */
    public void markRackDirty() {
        dirty = true;
        hologramChanged();
        if (level instanceof ServerLevel server && alive && !isRemoved()) {
            LabTubes.neighbourChanged(server, worldPosition);
        }
    }

    /** Whether the controller is loaded and not removed. */
    protected boolean isLive() {
        return alive && !isRemoved();
    }

    /**
     * Walks the rack again if an event marked it stale or the config changed, and updates the plots' membership;
     * returns whether it is formed. Cheap when nothing changed (a flag and a number). Server thread.
     */
    public boolean ensureFormed() {
        int generation = FarmsServerConfig.generation();
        if (!(level instanceof ServerLevel server) || !alive || isRemoved()) {
            return false;
        }
        if (!dirty && generation == formedGeneration) {
            return shape.formed();
        }
        dirty = false;
        formedGeneration = generation;
        forming = true;
        try {
            return form(server);
        } finally {
            forming = false;
            showLamp();
        }
    }

    // A plot's controller is this very block entity or another one; identity is the point.
    @SuppressWarnings("ReferenceEquality")
    private boolean form(ServerLevel server) {
        boolean wasFormed = shape.formed();
        int before = plots.size();
        LongArrayList bridgesBefore = shape.bridges();
        shape = RackScan.scan(cells(server), worldPosition.asLong(), maxPlots(), maxLayers(), maxAisle(),
                joinsDiagonally());
        ReferenceOpenHashSet<P> members = new ReferenceOpenHashSet<>();
        LongArrayList found = shape.plots();
        for (int i = 0; i < found.size(); i++) {
            P plot = asPlot(server.getBlockEntity(BlockPos.of(found.getLong(i))));
            if (plot != null && !plot.isRemoved()) {
                members.add(plot);
            }
        }
        for (int i = 0; i < plots.size(); i++) {
            P old = plots.get(i);
            if (!members.contains(old) && old.rack() == this) {
                attach(old, false);
            }
        }
        ObjectArrayList<P> old = new ObjectArrayList<>(plots);
        plots.clear();
        byOffset.clear();
        for (int i = 0; i < found.size(); i++) {
            P plot = asPlot(server.getBlockEntity(BlockPos.of(found.getLong(i))));
            if (plot != null && members.contains(plot)) {
                RackController<?> previous = plot.rack();
                if (previous != null && previous != this) {
                    // The plot changed racks (a split, a merge): the other controller and its lab look again too.
                    previous.markRackDirty();
                }
                plots.add(plot);
                byOffset.put(offsetOf(plot.getBlockPos()), plot);
            }
        }
        // After the lists are whole: a plot's zone specimen depends on what the zone's other plots take.
        for (int i = 0; i < plots.size(); i++) {
            P plot = plots.get(i);
            attach(plot, true);
            plot.resolvePlant();
        }
        if (!old.equals(plots)) {
            shapeRevision++;
        }
        if (shape.formed()) {
            zones.prune(byOffset.keySet(), maxPlots());
        }
        running = 0;
        full = 0;
        for (int i = 0; i < plots.size(); i++) {
            countLamp(plots.get(i).lamp(), 1);
        }
        // A config change re-forms without a block event: the lab is told here, outside its own look.
        if (!collecting
                && (wasFormed != shape.formed() || before != plots.size() || !bridgesBefore.equals(shape.bridges()))) {
            LabTubes.neighbourChanged(server, worldPosition);
        }
        return shape.formed();
    }

    /** A plot of this rack changed its lamp: the controller's lamp follows the counts, never a walk of the plots. */
    void plotLampChanged(PlotLamp from, PlotLamp to) {
        if (forming) {
            return;
        }
        countLamp(from, -1);
        countLamp(to, 1);
        showLamp();
    }

    private void countLamp(PlotLamp lamp, int by) {
        if (lamp == PlotLamp.RUN) {
            running = Math.max(0, running + by);
        } else if (lamp == PlotLamp.FULL) {
            full = Math.max(0, full + by);
        }
    }

    /** Sets the lamp in the block state when it changed: off unformed, amber with a full plot, mint running. */
    private void showLamp() {
        if (!(level instanceof ServerLevel server) || isRemoved() || !alive
                || !Racks.isChunkLoaded(server, worldPosition)) {
            return;
        }
        PlotLamp lamp = !shape.formed()
                ? PlotLamp.OFF
                : full > 0 ? PlotLamp.FULL : running > 0 ? PlotLamp.RUN : PlotLamp.IDLE;
        BlockState state = getBlockState();
        EnumProperty<PlotLamp> property = lampProperty();
        if (state.hasProperty(property) && state.getValue(property) != lamp) {
            server.setBlock(worldPosition, state.setValue(property, lamp), Block.UPDATE_CLIENTS);
        }
    }

    /** Whether the rack is formed, walking it again first if it is stale. */
    public boolean isFormed() {
        return ensureFormed();
    }

    /** Whether the rack formed, or the first reason it did not; walks it again first if it is stale. */
    public RackScan.Result result() {
        ensureFormed();
        return shape.result();
    }

    /** The rack's plots, in layer order; empty unless formed. Live, read only. */
    public ObjectArrayList<P> plots() {
        ensureFormed();
        return plots;
    }

    /**
     * Bumped whenever the rack's plots or their order change; an open screen sends the rack's shape again when it
     * moved, and edits made against an older shape are refused.
     */
    public int shapeRevision() {
        ensureFormed();
        return shapeRevision;
    }

    /** The rack's layer count; 0 unless formed. */
    public int layers() {
        ensureFormed();
        return shape.layers();
    }

    /**
     * Adds the formed rack's plots to {@code out} for the lab's look at its tubes, each once; nothing while the rack is
     * not formed. Called by the lab only, on tube and neighbour events.
     */
    public void collectPlots(ObjectArrayList<LabSpecimen> out) {
        collecting = true;
        try {
            if (!ensureFormed()) {
                return;
            }
        } finally {
            collecting = false;
        }
        boolean empty = out.isEmpty();
        for (int i = 0; i < plots.size(); i++) {
            P plot = plots.get(i);
            if (empty || !out.contains(plot)) {
                out.add(plot);
            }
        }
    }

    /**
     * Adds the formed rack's Gene Bridge cells (FM7 item 4) to {@code out} for the lab's look at its tubes, each once
     * ({@code seen} holds what {@code out} has already), after {@link #collectPlots}: a cell runs on the MU of the lab
     * its rack's controller joins, without a tube of its own (owner 2026-12-11). Cells in chunks that are not present
     * are skipped. Called by the lab only.
     */
    public void collectBridges(ObjectArrayList<LabMachine> out, Set<LabMachine> seen) {
        if (!shape.formed() || !(level instanceof ServerLevel server)) {
            return;
        }
        LongArrayList cells = shape.bridges();
        for (int i = 0; i < cells.size(); i++) {
            long pos = cells.getLong(i);
            if (Conduits.isChunkPresent(server, BlockPos.getX(pos), BlockPos.getZ(pos))
                    && server.getBlockEntity(BlockPos.of(pos)) instanceof LabMachine bridge && !bridge.isRemoved()
                    && seen.add(bridge)) {
                out.add(bridge);
            }
        }
    }

    /** The positions of the formed rack's Gene Bridge cells (their lower halves); empty unless formed. Read only. */
    public LongArrayList bridges() {
        ensureFormed();
        return shape.bridges();
    }

    /** The lab the rack's plots belong to, or empty while none took them. */
    public Optional<LabNetwork> lab() {
        for (int i = 0; i < plots.size(); i++) {
            LabNetwork lab = plots.get(i).labOrNull();
            if (lab != null) {
                return Optional.of(lab);
            }
        }
        return Optional.empty();
    }

    /** The status line: the plot and layer counts of a formed rack, or why it did not form. */
    public Component statusLine() {
        RackScan.Result result = result();
        String key = statusKeyPrefix() + result.name().toLowerCase(Locale.ROOT);
        if (result == RackScan.Result.FORMED) {
            return Component.translatable(key, plots.size(), shape.layers());
        }
        return Component.translatable(key);
    }

    /** Something every plot depends on changed: the lab's rolls look again. */
    protected void labChanged() {
        hologramChanged();
        LabNetwork lab = lab().orElse(null);
        if (lab != null) {
            lab.vatChanged();
        }
    }

    // ---- zones

    /** The rack's zones (FM5 item 3c); change plots' zones through {@link #assignZone} and {@link #unassignZone}. */
    public RackZones zones() {
        return zones;
    }

    /** The key {@link RackZones} files the plot at {@code plot} under: its offset from this controller. */
    public long offsetOf(BlockPos plot) {
        return BlockPos.asLong(plot.getX() - worldPosition.getX(), plot.getY() - worldPosition.getY(),
                plot.getZ() - worldPosition.getZ());
    }

    /** The formed rack's plot at {@code pos}, or null for none. */
    public @Nullable P plotAt(BlockPos pos) {
        ensureFormed();
        return byOffset.get(offsetOf(pos));
    }

    /**
     * Puts the plot at {@code plot} into zone {@code zone} ({@link RackZones#NONE} takes it out of any); for the screen
     * and the zone tool. Returns whether anything changed: false when {@code plot} is not a plot of this formed rack or
     * the zone does not exist. Server thread.
     */
    public boolean assignZone(BlockPos plot, int zone) {
        if (plotAt(plot) == null) {
            return false;
        }
        return zones.assign(offsetOf(plot), zone);
    }

    /** Takes the plot at {@code plot} out of its zone; false when it is in none or not a plot of this rack. */
    public boolean unassignZone(BlockPos plot) {
        return plotAt(plot) != null && zones.unassign(offsetOf(plot));
    }

    /** The zone of the plot at {@code plot}, or {@link RackZones#NONE}. */
    public int zoneAt(BlockPos plot) {
        return zones.zoneOf(offsetOf(plot));
    }

    /**
     * Makes a zone named {@code name}, or "Zone" and its number when blank, with the lowest free id; returns the id, or
     * {@link RackZones#NONE} when the rack has the kind's most zones already.
     */
    public int createZone(String name) {
        return zones.create(name, Component.translatable(zoneNameKey()).getString(), maxZones());
    }

    /** The specimen {@code plot} holds: its own, else its zone's, else none. Read only. */
    ItemStack plantOf(RackPlot<?> plot) {
        if (!plot.specimen().isEmpty()) {
            return plot.specimen();
        }
        RackZones.Zone zone = zones.zone(zones.zoneOf(offsetOf(plot.getBlockPos())));
        if (zone == null) {
            return ItemStack.EMPTY;
        }
        ItemStack specimen = zone.specimen();
        // A plot that cannot take the zone's animal (a normal stall, a horse) is skipped while another plot of the zone
        // takes it; when none does, every plot keeps it and shows why it refuses, so nothing is lost.
        if (specimen.isEmpty() || plot.takes(specimen) || !zoneTakes(zone.id(), specimen)) {
            return specimen;
        }
        return ItemStack.EMPTY;
    }

    /**
     * Whether a plot of zone {@code zoneId} takes {@code stack} as its specimen now; true for a zone without plots
     * (nothing refuses it yet). Walks the plots: for edits and rack changes, never per tick.
     */
    boolean zoneTakes(int zoneId, ItemStack stack) {
        boolean any = false;
        for (int i = 0; i < plots.size(); i++) {
            P plot = plots.get(i);
            if (zones.zoneOf(offsetOf(plot.getBlockPos())) == zoneId) {
                any = true;
                if (plot.takes(stack)) {
                    return true;
                }
            }
        }
        return !any;
    }

    /**
     * The rate the player set for {@code plot}: its own, else its zone's, else the rack's; before a pack's locked rate
     * and research.
     */
    RateMode chosenRateOf(RackPlot<?> plot) {
        long offset = offsetOf(plot.getBlockPos());
        RateMode own = zones.rateOverride(offset);
        if (own != null) {
            return own;
        }
        RackZones.Zone zone = zones.zone(zones.zoneOf(offset));
        return zone == null ? chosenRate : zone.rate();
    }

    /** The rate a plot set to {@code set} runs at: Normal while the owner's team has not researched it. */
    public RateMode runRate(RateMode set) {
        if (set == RateMode.NORMAL) {
            return set;
        }
        ensureResearch();
        boolean locked = set == RateMode.BOOST ? boostLocked : autoLocked;
        return locked ? RateMode.NORMAL : set;
    }

    /**
     * Whether a player may set a rate to {@code mode}: Normal always, the others once the owner's team researched them,
     * and nothing while a pack locks the rate.
     */
    public boolean mayChooseRate(RateMode mode) {
        if (FarmsServerConfig.ratesLockedMode() != RateLock.OFF) {
            return false;
        }
        FarmsGate gate = gates.ofRate(mode);
        return gate == null || !(level instanceof ServerLevel server) || gate.test(server, owner);
    }

    private void zonesChanged() {
        researchKnown = false;
        setChanged();
        labChanged();
    }

    // ---- upgrades and rate

    /** The controller's slots, the upgrade slots first. */
    public ItemSlots slots() {
        return slots;
    }

    /** The rack's upgrade slots on Lib's upgrade api. */
    public UpgradeSlots upgrades() {
        return upgrades;
    }

    /** Upgrade slots of this controller, the first of {@link #slots()}. */
    public int upgradeCount() {
        return upgradeCount;
    }

    /** Puts one of {@code stack} into the first free upgrade slot that takes it; returns whether it went in. */
    public boolean insertCard(ItemStack stack) {
        if (!upgradeSpec.accepts(stack)) {
            return false;
        }
        return insertOne(stack, 0, upgradeCount);
    }

    /** Puts one of {@code stack} into the first free slot of {@code from} to {@code to} (exclusive) taking it. */
    protected boolean insertOne(ItemStack stack, int from, int to) {
        for (int slot = from; slot < to; slot++) {
            if (slots.stack(slot).isEmpty() && !slots.unknown(slot) && slots.accepts(slot, stack)) {
                slots.set(slot, stack.copyWithCount(1));
                return true;
            }
        }
        return false;
    }

    /** Takes the card out of the last filled upgrade slot; empty when there is none. */
    public ItemStack takeCard() {
        return takeLast(0, upgradeCount);
    }

    /** Takes the stack out of the last filled slot of {@code from} to {@code to} (exclusive); empty for none. */
    protected ItemStack takeLast(int from, int to) {
        for (int slot = to - 1; slot >= from; slot--) {
            ItemStack card = slots.stack(slot);
            if (!card.isEmpty()) {
                ItemStack taken = card.copy();
                slots.set(slot, ItemStack.EMPTY);
                return taken;
            }
        }
        return ItemStack.EMPTY;
    }

    private void slotChanged(int slot) {
        setChanged();
        if (slot >= boosterFirst) {
            // A booster changes the loot only, which each plot's success reads from the slot: nothing looks again, so a
            // catalyst's wear per cycle costs no more than the save.
            return;
        }
        if (slot < upgradeCount) {
            upgrades.invalidate();
            gatedTotalsKnown = false;
        }
        researchKnown = false;
        otherSlotChanged(slot);
        // A shorter cycle starts at the lab's next look; running ones are kept otherwise.
        labChanged();
    }

    /** Slot {@code slot} changed (any slot, upgrades included); for the kind's own slots. Nothing by default. */
    protected void otherSlotChanged(int slot) {
    }

    /** The climate card slot all plots share ({@link Boosters}). */
    public int climateSlot() {
        return boosterFirst + Boosters.CLIMATE;
    }

    /** The biome tag the controller's climate card records, for every plot; null without one. */
    public @Nullable TagKey<Biome> climate() {
        return Boosters.climate(slots, climateSlot());
    }

    /** The catalyst slot all plots share ({@link Boosters}). */
    public int catalystSlot() {
        return boosterFirst + Boosters.CATALYST;
    }

    /** The tier of the catalyst in the catalyst slot, 0 for none. */
    public int catalystTier() {
        return CatalystItem.tierOf(slots.stack(catalystSlot()));
    }

    /**
     * Whether the catalyst opens drops in a plot's loot; the kind answers, false by default (crops have no drops that
     * need a killer).
     */
    public boolean catalystOpens() {
        return false;
    }

    /** Cycle speed in percent of the researched speed cards; 100 for none. */
    public int speedPercent() {
        return gatedTotals() ? gatedSpeed : (int) upgrades.total(VatUpgrades.SPEED);
    }

    /** Rolls per cycle of the researched batch cards; 1 for none. */
    public int kills() {
        return gatedTotals() ? gatedKills : (int) upgrades.total(VatUpgrades.BATCH);
    }

    /** The rate the rack is set to: the pack's locked rate if any, else the player's choice; before research. */
    public RateMode setRate() {
        RateMode locked = FarmsServerConfig.ratesLockedMode().mode();
        return locked != null ? locked : chosenRate;
    }

    /**
     * The rate plots in no zone and without their own rate run at: Normal while the owner's team has not researched the
     * rate the rack is set to.
     */
    public RateMode rateMode() {
        return runRate(setRate());
    }

    /** The rate the player chose. */
    public RateMode chosenRate() {
        return chosenRate;
    }

    /** Sets the player's rate; ignored for a rate the owner's team has not researched. */
    public void setRateMode(RateMode mode) {
        if (mode != chosenRate && !mayChooseRate(mode)) {
            return;
        }
        setChosenRate(mode);
    }

    /** Sets the saved rate without asking research; for tests, the showcase and a placed item's settings. */
    public void setChosenRate(RateMode mode) {
        if (mode == chosenRate || FarmsServerConfig.ratesLockedMode() != RateLock.OFF) {
            return;
        }
        chosenRate = mode;
        researchKnown = false;
        for (int i = 0; i < plots.size(); i++) {
            plots.get(i).resolvePlant();
        }
        setChanged();
        labChanged();
    }

    // ---- research

    @Override
    public OwnerRecord ownerRecord() {
        return owner;
    }

    /** Sets who owns the rack, the player who placed the controller. */
    public void setOwner(OwnerRecord value) {
        if (!value.equals(owner)) {
            owner = value;
            researchKnown = false;
            stopWaiting();
            setChanged();
            labChanged();
        }
    }

    /** The placing player owns the rack; a placed item's cards and rate were loaded before. */
    public void placedBy(OwnerRecord placer) {
        if (!owner.isOwned()) {
            setOwner(placer);
        }
    }

    /** Whether specimens needing {@code medium} idle for lack of the owner's research, as last asked. */
    public boolean isMediumLocked(MediumTier medium) {
        ensureResearch();
        return switch (medium) {
            case BASIC -> false;
            case ENRICHED -> enrichedLocked;
            case ADVANCED -> advancedLocked;
        };
    }

    /** One bit per upgrade slot whose card the owner's team has not researched, as last asked. */
    public int lockedCards() {
        ensureResearch();
        return lockedCards;
    }

    /**
     * Asks research again for the cards, the rate and the medium tiers, at most once per game tick however many plots
     * ask (each plot's pass asks); a check that changes nothing compares a few fields and allocates nothing.
     */
    public void refreshResearch(ServerLevel at) {
        int generation = FarmsServerConfig.generation();
        long now = at.getGameTime();
        if (researchKnown && researchGeneration == generation && researchCheckedAt == now) {
            return;
        }
        if (!researchKnown || researchGeneration != generation) {
            researchKnown = true;
            researchGeneration = generation;
            resolveGates();
        }
        researchCheckedAt = now;
        int cards = 0;
        for (int i = 0; i < upgradeCount; i++) {
            FarmsGate.Cache card = cardGates[i];
            if (card != null && !card.test(at, owner)) {
                cards |= 1 << i;
                wanted[i] = card.gate().deciding(at.getServer());
            } else {
                wanted[i] = null;
            }
        }
        boolean boostOff = !boostGate.test(at, owner);
        boolean autoOff = !autoGate.test(at, owner);
        wanted[boostGateIndex] = boostOff && usesRate(RateMode.BOOST)
                ? boostGate.gate().deciding(at.getServer())
                : null;
        wanted[autoGateIndex] = autoOff && usesRate(RateMode.AUTO) ? autoGate.gate().deciding(at.getServer()) : null;
        enrichedLocked = !enrichedGate.test(at, owner);
        wanted[enrichedGateIndex] = enrichedLocked ? enrichedGate.gate().deciding(at.getServer()) : null;
        advancedLocked = !advancedGate.test(at, owner);
        wanted[advancedGateIndex] = advancedLocked ? advancedGate.gate().deciding(at.getServer()) : null;
        refreshMoreResearch(at, wanted, upgradeCount + 4);
        if (boostOff != boostLocked || autoOff != autoLocked) {
            boostLocked = boostOff;
            autoLocked = autoOff;
            // The running cycles were timed at the other rate: the next pass starts fresh ones.
            for (int i = 0; i < plots.size(); i++) {
                plots.get(i).setNextRoll(-1);
            }
        }
        if (cards != lockedCards) {
            lockedCards = cards;
            gatedTotalsKnown = false;
        }
        waitOn();
    }

    /**
     * The kind's own research, asked with the rest: fills {@code wanted} from {@code from} on with the gates the
     * controller waits on (null for none). Must not allocate. Nothing by default.
     */
    protected void refreshMoreResearch(ServerLevel at, @Nullable Gate[] wanted, int from) {
    }

    /** Asks research again if it is stale; for the kind's getters. */
    protected void ensureResearch() {
        if (level instanceof ServerLevel server) {
            refreshResearch(server);
        }
    }

    /** Research must be asked again on the next look (a card or setting changed). */
    protected void researchStale() {
        researchKnown = false;
    }

    /** Whether the rack, a zone or a plot is set to {@code mode}; asked when research is looked at again. */
    private boolean usesRate(RateMode mode) {
        RateMode locked = FarmsServerConfig.ratesLockedMode().mode();
        if (locked != null) {
            return locked == mode;
        }
        return chosenRate == mode || zones.uses(mode);
    }

    // Gates are one object per unlock id.
    @SuppressWarnings("ReferenceEquality")
    private void resolveGates() {
        for (int i = 0; i < upgradeCount; i++) {
            FarmsGate ofCard = slots.stack(i).getItem() instanceof VatUpgradeItem card
                    ? gates.cards().of(card.kind(), card.tier())
                    : null;
            FarmsGate.Cache cache = cardGates[i];
            if (ofCard == null) {
                cardGates[i] = null;
            } else if (cache == null || cache.gate() != ofCard) {
                cardGates[i] = ofCard.cache();
            }
        }
    }

    private boolean gatedTotals() {
        ensureResearch();
        if (lockedCards == 0) {
            return false;
        }
        int generation = FarmsServerConfig.generation();
        if (!gatedTotalsKnown || gatedGeneration != generation) {
            gatedTotalsKnown = true;
            gatedGeneration = generation;
            gatedSpeed = (int) gatedTotal(VatUpgrades.SPEED);
            gatedKills = (int) gatedTotal(VatUpgrades.BATCH);
        }
        return true;
    }

    // Kinds are one object each.
    @SuppressWarnings("ReferenceEquality")
    private long gatedTotal(UpgradeKind kind) {
        long sum = 0;
        int cards = 0;
        for (int i = 0; i < upgradeCount; i++) {
            ItemStack stack = slots.stack(i);
            if ((lockedCards & 1 << i) == 0 && upgradeSpec.accepts(stack)
                    && stack.getItem() instanceof VatUpgradeItem card && card.upgradeKind() == kind) {
                sum += kind.contribution(card.upgradeValue(), 1);
                cards++;
            }
        }
        return kind.total(sum, cards);
    }

    // Gates are one object per unlock id.
    @SuppressWarnings("ReferenceEquality")
    private void waitOn() {
        boolean same = true;
        for (int i = 0; i < waitingOn.length; i++) {
            if (waitingOn[i] != wanted[i]) {
                same = false;
                break;
            }
        }
        if (same) {
            return;
        }
        stopWaiting();
        for (int i = 0; i < wanted.length; i++) {
            Gate gate = wanted[i];
            if (gate != null) {
                Waiters.add(gate, this, researchWake);
            }
            waitingOn[i] = gate;
        }
    }

    private void stopWaiting() {
        Waiters.removeAll(this);
        Arrays.fill(waitingOn, null);
    }

    private void researchMayHaveChanged() {
        stopWaiting();
        researchKnown = false;
        labChanged();
    }

    // ---- life cycle

    @Override
    public void onLoad() {
        super.onLoad();
        alive = true;
        // Loaded after the tubes beside it (its chunk, or a reload): the rack is walked and the lab looks again.
        markRackDirty();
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

    /** The controller is gone or unloading: its plots leave the rack and it stops waiting on research. */
    // As in form: identity is the point.
    @SuppressWarnings("ReferenceEquality")
    protected void leave() {
        alive = false;
        dirty = true;
        stopWaiting();
        researchKnown = false;
        for (int i = 0; i < plots.size(); i++) {
            P plot = plots.get(i);
            if (plot.rack() == this) {
                attach(plot, false);
            }
        }
        plots.clear();
        byOffset.clear();
        shapeRevision++;
        shape = RackScan.none();
    }

    /** Whether the controller holds nothing worth keeping on its dropped item: no items, the Normal rate, no zones. */
    public boolean isPristine() {
        for (int slot = 0; slot < slots.size(); slot++) {
            if (!slots.stack(slot).isEmpty() || slots.unknown(slot)) {
                return false;
            }
        }
        return slots.overflow().isEmpty() && chosenRate == RateMode.NORMAL && zones.isEmpty();
    }

    /** The controller's item with its contents and settings, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /**
     * Puts the contents, the rate and the zones with their specimens on {@code stack} (its block entity data); nothing
     * for a pristine controller.
     */
    public void writeContents(ItemStack stack, HolderLookup.Provider registries) {
        if (isPristine()) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        saveContents(TagValueOutput.wrap(PortSaving.reporter(this), registries, tag), tag, registries);
        saveZones(tag, registries);
        stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), tag));
    }

    /** Saves what the dropped item carries: the slots and the rate, and the kind's own contents after them. */
    protected void saveContents(ValueOutput out, CompoundTag tag, HolderLookup.Provider registries) {
        slots.save(SaveViews.output(out.child(ITEMS)));
        if (chosenRate != RateMode.NORMAL) {
            out.putString(RATE_MODE, chosenRate.name().toLowerCase(Locale.ROOT));
        }
    }

    private void saveZones(CompoundTag tag, HolderLookup.Provider registries) {
        if (!zones.isEmpty()) {
            CompoundTag saved = new CompoundTag();
            zones.save(saved, registries);
            tag.put(ZONES, saved);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), registries, tag);
        saveContents(out, tag, registries);
        if (owner.isOwned()) {
            out.store(OWNER, UUIDUtil.CODEC, owner.owner());
        }
        saveZones(tag, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ValueInput in = TagValueInput.create(PortSaving.reporter(this), registries, tag);
        in.child(ITEMS).map(SaveViews::input).ifPresent(slots::load);
        chosenRate = RackZones.parseRate(Nbt.getStringOr(in, RATE_MODE, ""));
        loadContents(in, tag, registries);
        zones.load(tag.getCompound(ZONES), registries);
        OwnerRecord saved = in.read(OWNER, UUIDUtil.CODEC).map(GelVat::ownedBy).orElse(OwnerRecord.UNOWNED);
        if (saved.isOwned() || !owner.isOwned()) {
            owner = saved;
        }
        upgrades.invalidate();
        gatedTotalsKnown = false;
        researchKnown = false;
    }

    /** Loads the kind's own contents that {@link #saveContents} wrote. Nothing by default. */
    protected void loadContents(ValueInput in, CompoundTag tag, HolderLookup.Provider registries) {
    }

    /** Walks the rack again now; for GameTests that change blocks without events. */
    @VisibleForTesting
    public void rescanNow() {
        dirty = true;
        ensureFormed();
    }
}
