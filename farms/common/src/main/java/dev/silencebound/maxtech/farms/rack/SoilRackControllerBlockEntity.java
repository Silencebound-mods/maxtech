package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.RateLock;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.farms.vat.VatUpgrades;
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
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.VisibleForTesting;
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
public final class SoilRackControllerBlockEntity extends BlockEntity implements Owned {
    /** Upgrade slots per rack, as on a mineral vat. */
    public static final int UPGRADES = 4;
    /** The upgrade slots: speed and batch cards. */
    public static final UpgradeSlots.Spec UPGRADE_SLOTS = UpgradeSlots.spec(UPGRADES).accept(VatUpgrades.SPEED)
            .accept(VatUpgrades.BATCH).reloadsWith(FarmsServerConfig::generation).build();
    /** The slots' shape. */
    public static final ItemSlots.Builder SHAPE = ItemSlots.builder(UPGRADES).input(0, UPGRADES, UPGRADE_SLOTS::accepts)
            .limit(0, UPGRADES, 1);
    private static final String ITEMS = "items";
    private static final String RATE_MODE = "rate_mode";
    private static final String DISPLAY = "display";
    private static final String OWNER = "owner";
    /** Wanted gates: the cards, the rate, enriched and advanced plants. */
    private static final int GATES = UPGRADES + 3;

    private final ItemSlots slots = SHAPE.build(this::slotChanged);
    private final RackLook look = new RackLook();
    private final UpgradeSlots upgrades = UPGRADE_SLOTS.over(slots, 0);
    private RateMode chosenRate = RateMode.NORMAL;
    private OwnerRecord owner = OwnerRecord.UNOWNED;
    private boolean alive = true;

    private boolean dirty = true;
    private int formedGeneration = -1;
    private boolean collecting;
    private RackScan.Shape shape = new RackScan.Shape(RackScan.Result.NO_TRAYS, new LongArrayList(), 0, 0);
    private final ObjectArrayList<SoilTrayBlockEntity> plots = new ObjectArrayList<>();

    private boolean researchKnown;
    private int researchGeneration;
    private long researchCheckedAt = Long.MIN_VALUE;
    private final FarmsGate.@Nullable Cache[] cardGates = new FarmsGate.Cache[UPGRADES];
    private FarmsGate.@Nullable Cache rateGate;
    private final FarmsGate.Cache enrichedGate = FarmsGates.CROP_ENRICHED.cache();
    private final FarmsGate.Cache advancedGate = FarmsGates.CROP_ADVANCED.cache();
    private int lockedCards;
    private boolean rateLocked;
    private boolean enrichedLocked;
    private boolean advancedLocked;
    private boolean gatedTotalsKnown;
    private int gatedGeneration;
    private int gatedSpeed;
    private int gatedKills;
    private final @Nullable Gate[] waitingOn = new Gate[GATES];
    private final @Nullable Gate[] wanted = new Gate[GATES];
    private final Runnable researchWake = this::researchMayHaveChanged;

    public SoilRackControllerBlockEntity(BlockPos pos, BlockState state) {
        super(SoilRackContent.CONTROLLER_ENTITY.get(), pos, state);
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

    /**
     * Walks the rack again if an event marked it stale or the config changed, and updates the trays' membership;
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
        boolean wasFormed = shape.formed();
        int before = plots.size();
        shape = RackScan.scan(SoilRacks.cells(server), worldPosition.asLong(), FarmsServerConfig.cropsMaxPlotsPerRack(),
                FarmsServerConfig.cropsMaxLayersPerRack());
        ReferenceOpenHashSet<SoilTrayBlockEntity> members = new ReferenceOpenHashSet<>();
        LongArrayList found = shape.plots();
        for (int i = 0; i < found.size(); i++) {
            if (server.getBlockEntity(BlockPos.of(found.getLong(i))) instanceof SoilTrayBlockEntity tray
                    && !tray.isRemoved()) {
                members.add(tray);
            }
        }
        for (int i = 0; i < plots.size(); i++) {
            SoilTrayBlockEntity old = plots.get(i);
            if (!members.contains(old) && old.rack() == this) {
                old.setRack(null);
            }
        }
        plots.clear();
        for (int i = 0; i < found.size(); i++) {
            if (server.getBlockEntity(BlockPos.of(found.getLong(i))) instanceof SoilTrayBlockEntity tray
                    && members.contains(tray)) {
                SoilRackControllerBlockEntity previous = tray.rack();
                if (previous != null && previous != this) {
                    // The tray changed racks (a split, a merge): the other controller and its lab look again too.
                    previous.markRackDirty();
                }
                tray.setRack(this);
                plots.add(tray);
            }
        }
        // A config change re-forms without a block event: the lab is told here, outside its own look.
        if (!collecting && (wasFormed != shape.formed() || before != plots.size())) {
            LabTubes.neighbourChanged(server, worldPosition);
        }
        return shape.formed();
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
    public ObjectArrayList<SoilTrayBlockEntity> plots() {
        ensureFormed();
        return plots;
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
            SoilTrayBlockEntity plot = plots.get(i);
            if (empty || !out.contains(plot)) {
                out.add(plot);
            }
        }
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
        if (result == RackScan.Result.FORMED) {
            return Component.translatable(result.translationKey(), plots.size(), shape.layers());
        }
        return Component.translatable(result.translationKey());
    }

    /** Something every plot depends on changed: the lab's rolls look again. */
    private void labChanged() {
        hologramChanged();
        LabNetwork lab = lab().orElse(null);
        if (lab != null) {
            lab.vatChanged();
        }
    }

    // ---- upgrades and rate

    /** The rack's upgrade slots. */
    public ItemSlots slots() {
        return slots;
    }

    /** The rack's upgrade slots on Lib's upgrade api. */
    public UpgradeSlots upgrades() {
        return upgrades;
    }

    /** Puts one of {@code stack} into the first free upgrade slot that takes it; returns whether it went in. */
    public boolean insertCard(ItemStack stack) {
        if (!UPGRADE_SLOTS.accepts(stack)) {
            return false;
        }
        for (int slot = 0; slot < UPGRADES; slot++) {
            if (slots.stack(slot).isEmpty() && !slots.unknown(slot)) {
                slots.set(slot, stack.copyWithCount(1));
                return true;
            }
        }
        return false;
    }

    /** Takes the card out of the last filled upgrade slot; empty when there is none. */
    public ItemStack takeCard() {
        for (int slot = UPGRADES - 1; slot >= 0; slot--) {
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
        upgrades.invalidate();
        gatedTotalsKnown = false;
        researchKnown = false;
        // A shorter cycle starts at the lab's next look; running ones are kept otherwise.
        labChanged();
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

    /** The rate the plots run at: Normal while the owner's team has not researched the rate it is set to. */
    public RateMode rateMode() {
        RateMode base = setRate();
        if (base == RateMode.NORMAL) {
            return base;
        }
        ensureResearch();
        return rateLocked ? RateMode.NORMAL : base;
    }

    /** The rate the player chose. */
    public RateMode chosenRate() {
        return chosenRate;
    }

    /** Sets the player's rate; ignored for a rate the owner's team has not researched. */
    public void setRateMode(RateMode mode) {
        FarmsGate gate = FarmsGates.ofCropRate(mode);
        if (mode != chosenRate && gate != null && level instanceof ServerLevel server && !gate.test(server, owner)) {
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
    void placedBy(OwnerRecord placer) {
        if (!owner.isOwned()) {
            setOwner(placer);
        }
    }

    /** Whether plants needing {@code medium} idle for lack of the owner's research, as last asked. */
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
        for (int i = 0; i < UPGRADES; i++) {
            FarmsGate.Cache card = cardGates[i];
            if (card != null && !card.test(at, owner)) {
                cards |= 1 << i;
                wanted[i] = card.gate().deciding(at.getServer());
            } else {
                wanted[i] = null;
            }
        }
        FarmsGate.Cache rate = rateGate;
        boolean rateOff = rate != null && !rate.test(at, owner);
        wanted[UPGRADES] = rateOff && rate != null ? rate.gate().deciding(at.getServer()) : null;
        enrichedLocked = !enrichedGate.test(at, owner);
        wanted[UPGRADES + 1] = enrichedLocked ? enrichedGate.gate().deciding(at.getServer()) : null;
        advancedLocked = !advancedGate.test(at, owner);
        wanted[UPGRADES + 2] = advancedLocked ? advancedGate.gate().deciding(at.getServer()) : null;
        if (rateOff != rateLocked) {
            rateLocked = rateOff;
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

    private void ensureResearch() {
        if (level instanceof ServerLevel server) {
            refreshResearch(server);
        }
    }

    // Gates are one object per unlock id.
    @SuppressWarnings("ReferenceEquality")
    private void resolveGates() {
        FarmsGate ofRate = FarmsGates.ofCropRate(setRate());
        FarmsGate.Cache rate = rateGate;
        if (ofRate == null) {
            rateGate = null;
        } else if (rate == null || rate.gate() != ofRate) {
            rateGate = ofRate.cache();
        }
        for (int i = 0; i < UPGRADES; i++) {
            FarmsGate ofCard = slots.stack(i).getItem() instanceof VatUpgradeItem card
                    ? FarmsGates.ofCropCard(card.kind(), card.tier())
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
        for (int i = 0; i < UPGRADES; i++) {
            ItemStack stack = slots.stack(i);
            if ((lockedCards & 1 << i) == 0 && UPGRADE_SLOTS.accepts(stack)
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
    public void hologramChanged() {
        if (look.pending() || !alive || isRemoved() || !(level instanceof ServerLevel server)) {
            return;
        }
        look.setPending(true);
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    /** Makes the panel again and sends it to clients if it differs from the last one sent; the scheduled tick's. */
    public void refreshHologram() {
        look.setPending(false);
        if (!alive || isRemoved() || !(level instanceof ServerLevel)) {
            return;
        }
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
    public RackLook look() {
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
        if (level instanceof ServerLevel && alive) {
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

    /** The controller is gone or unloading: its trays leave the rack and it stops waiting on research. */
    private void leave() {
        alive = false;
        dirty = true;
        look.setPending(false);
        stopWaiting();
        researchKnown = false;
        for (int i = 0; i < plots.size(); i++) {
            SoilTrayBlockEntity plot = plots.get(i);
            if (plot.rack() == this) {
                plot.setRack(null);
            }
        }
        plots.clear();
        shape = new RackScan.Shape(RackScan.Result.NO_TRAYS, new LongArrayList(), 0, 0);
    }

    /** Whether the controller holds nothing worth keeping on its dropped item: no cards and the Normal rate. */
    public boolean isPristine() {
        for (int slot = 0; slot < UPGRADES; slot++) {
            if (!slots.stack(slot).isEmpty() || slots.unknown(slot)) {
                return false;
            }
        }
        return slots.overflow().isEmpty() && chosenRate == RateMode.NORMAL
                && look.display().equals(RackLook.DEFAULT_DISPLAY);
    }

    /** The controller's item with its cards and rate, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /** Puts the cards and the rate on {@code stack} (its block entity data); nothing for a pristine controller. */
    public void writeContents(ItemStack stack, HolderLookup.Provider registries) {
        if (isPristine()) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        saveContents(TagValueOutput.wrap(PortSaving.reporter(this), registries, tag));
        stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), tag));
    }

    private void saveContents(ValueOutput out) {
        slots.save(SaveViews.output(out.child(ITEMS)));
        if (chosenRate != RateMode.NORMAL) {
            out.putString(RATE_MODE, chosenRate.name().toLowerCase(Locale.ROOT));
        }
        if (!look.display().equals(RackLook.DEFAULT_DISPLAY)) {
            out.store(DISPLAY, MachineDisplay.CODEC, look.display());
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), registries, tag);
        saveContents(out);
        if (owner.isOwned()) {
            out.store(OWNER, UUIDUtil.CODEC, owner.owner());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ValueInput in = TagValueInput.create(PortSaving.reporter(this), registries, tag);
        in.child(ITEMS).map(SaveViews::input).ifPresent(slots::load);
        chosenRate = parseRate(Nbt.getStringOr(in, RATE_MODE, ""));
        look.setDisplay(in.read(DISPLAY, MachineDisplay.CODEC).orElse(RackLook.DEFAULT_DISPLAY));
        OwnerRecord saved = in.read(OWNER, UUIDUtil.CODEC).map(GelVat::ownedBy).orElse(OwnerRecord.UNOWNED);
        if (saved.isOwned() || !owner.isOwned()) {
            owner = saved;
        }
        upgrades.invalidate();
        gatedTotalsKnown = false;
        researchKnown = false;
    }

    private static RateMode parseRate(String name) {
        for (RateMode mode : RateMode.values()) {
            if (mode.name().equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return RateMode.NORMAL;
    }

    /** Walks the rack again now; for GameTests that change blocks without events. */
    @VisibleForTesting
    public void rescanNow() {
        dirty = true;
        ensureFormed();
    }
}
