package dev.silencebound.maxtech.farms.mineral;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.farms.breeding.BreedingParent;
import dev.silencebound.maxtech.farms.breeding.BridgeHold;
import dev.silencebound.maxtech.farms.breeding.GeneBridges;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabPass;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.lab.TraitRuns;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.RateLock;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatSettings;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.farms.vat.VatUpgrades;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Waiters;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import net.minecraft.core.Direction;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeKind;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeSlots;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The mineral vat (Farms PRD 5.3, FM4 item 8; owner 2026-12-07): one block that holds one mineral specimen or crystal
 * seed (FM4 item 9: it stays, like a specimen, and grows the crystal of the tank's tier each cycle), four upgrade slots
 * (speed and batch cards), a drop filter and a rate ({@link RateMode}), with the gel vat's kind of screen
 * ({@link MineralVatMenu}). It never ticks and does no work itself: beside a lab tube it joins that lab
 * ({@link LabNetwork}) as a {@link LabSpecimen}, and the lab's one batched pass rolls its culture's outputs
 * ({@link MineralCulture}, from a datapack table per mineral) once per cycle into the hub's output. Minerals have no
 * danger class: a culture grows only in a medium of at least its tier (phosphorite basic, cinderite enriched, void salt
 * advanced) and otherwise pays nothing and rolls nothing ({@link MineralVatStatus}). A cycle's length and price come
 * from {@code minerals.*} in the config, its success from the specimen's stability on the class I curve.
 * <p>
 * Research is checked for the team of the player who placed the vat, as on the gel vat: an upgrade card or a rate the
 * team has not researched counts nothing, a culture output that names an unlock is not rolled without it, and
 * {@link FarmsGates#ofMineralMedium} is the gate of growing the culture at all (Nether and End minerals; FM4 item 10).
 * All of them are the Minerals tab's. The block drops itself with the specimen, the cards, the filter, the rate, its
 * display settings ({@link MachineDisplay}), redstone mode and label; never with its cycle, its owner, its front or its
 * place in the lab's order, which the placed block starts afresh.
 * <p>
 * The vat has no facing in its block state; its front, which the hologram panel's side counts from, is the side that
 * faced the player who placed it ({@link #placedFacing}), north for a vat placed by no one. Server thread only, but for
 * the values a client draws.
 */
public final class MineralVatBlockEntity extends BlockEntity implements LabSpecimen, Owned, BreedingParent {
    private static final String SHOWN = "shown";
    private static final String PANEL = "panel";
    private static final String DISPLAY = "display";
    private static final String FRONT = "front";
    private static final String REDSTONE = "redstone";
    private static final String LABEL = "label";
    /** The mineral a client draws; null for none. Client only. */
    private @Nullable ResourceLocation shown;
    /** What the hologram panel shows, as of the last {@link #refreshLook}; the server's. */
    private final MineralPanel panel = new MineralPanel();
    /** The panel a client draws, as last received; null on the server and while the vat holds no mineral. */
    private @Nullable MineralPanel shownPanel;
    /** How the vat shows itself: the server's own, and on a client as last received. */
    private MachineDisplay display = MachineDisplay.DEFAULT;
    /** The side that faced the placing player: the front the hologram's side counts from. */
    private Direction front = Direction.NORTH;
    private MachineLabel label = MachineLabel.NONE;
    private final RedstoneControl redstone = new RedstoneControl(this::setChanged, this::redstoneChanged, true);
    /** The client renderer's state for this vat; never on a dedicated server, never saved. */
    private @Nullable Object renderData;
    private int updatesSent;
    /** The specimen slot. */
    public static final int SPECIMEN = 0;
    /** The first of the upgrade slots. */
    public static final int UPGRADE_FIRST = 1;
    /** Upgrade slots per vat, as on the gel vat. */
    public static final int UPGRADES = 4;
    /** The catalyst slot, the first booster slot ({@link Boosters}). */
    public static final int CATALYST = UPGRADE_FIRST + UPGRADES;
    /** All slots. */
    public static final int SIZE = CATALYST + Boosters.COUNT;
    /** The upgrade slots: speed and batch cards; player-kill and shrink cards are for mobs. */
    public static final UpgradeSlots.Spec UPGRADE_SLOTS = UpgradeSlots.spec(UPGRADES).accept(VatUpgrades.SPEED)
            .accept(VatUpgrades.BATCH).reloadsWith(FarmsServerConfig::generation).build();
    /**
     * The slots' shape, from which a client menu builds its empty copy too: the specimen, the upgrades, the boosters. A
     * mineral's output has no drops a catalyst opens; the slots are there as on every specimen block.
     */
    public static final ItemSlots.Builder SHAPE = Boosters.shape(ItemSlots.builder(SIZE)
            .input(SPECIMEN, SPECIMEN + 1, MineralVatBlockEntity::accepts).limit(SPECIMEN, SPECIMEN + 1, 1)
            .input(UPGRADE_FIRST, CATALYST, UPGRADE_SLOTS::accepts).limit(UPGRADE_FIRST, CATALYST, 1), CATALYST);

    private static final Codec<SlotFilter<ItemKey>> FILTER_CODEC = SlotFilter.codec(ResourceTypes.ITEM,
            GelVat.FILTER_SLOTS, GelVat.FILTER_TAGS);
    private static final String ITEMS = "items";
    private static final String FILTER = "filter";
    private static final String NEXT_ROLL = "next_roll";
    private static final String RATE_MODE = "rate_mode";
    private static final String BOOSTING = "boosting";
    private static final String PLACED_AT = "placed_at";
    private static final String OWNER = "owner";

    private final ItemSlots slots = SHAPE.build(this::slotChanged);
    private final UpgradeSlots upgrades = UPGRADE_SLOTS.over(slots, UPGRADE_FIRST);
    private SlotFilter<ItemKey> filter = GelVat.NO_FILTER;
    private RateMode chosenRate = RateMode.NORMAL;
    private boolean boosting;
    private long nextRoll = -1;
    private long placedAt = -1;
    private OwnerRecord owner = OwnerRecord.UNOWNED;
    /** The Gene Bridge that breeds from this vat now, if any; the vat pauses meanwhile. */
    private final BridgeHold bridgeHold = new BridgeHold();
    private @Nullable LabNetwork lab;
    /** The vat's cluster as last built; null before the first look. */
    private @Nullable MineralCluster cluster;
    /** False once the block is removed or its chunk unloads. */
    private boolean alive = true;
    /** The culture of the specimen, looked up again after a slot change or a datapack load; null for none. */
    private @Nullable MineralCulture culture;
    private boolean cultureKnown;
    private int cultureGeneration = -1;
    /** The specimen's values, read once after each slot change. */
    private boolean numbersKnown;
    private int stability;
    private int growth = Specimen.MIN_VALUE;
    private int strength = Specimen.MIN_VALUE;
    private int gain = Specimen.MIN_VALUE;
    /** The specimen's traits as a mask of their bits; none for a crystal seed. */
    private int traits;
    private final TraitRuns traitRuns = new TraitRuns(this::setChanged);
    /** Whether the gates below were picked since the slots, the owner or the config last changed. */
    private boolean researchKnown;
    private int researchGeneration;
    /** The culture load the mineral gate was picked for. */
    private int gatesCultureGeneration = -1;
    private FarmsGate.@Nullable Cache mineralGate;
    private final FarmsGate.@Nullable Cache[] cardGates = new FarmsGate.Cache[UPGRADES];
    private FarmsGate.@Nullable Cache rateGate;
    /** The gates of the culture's outputs that name one, by output index; null where none. */
    private FarmsGate.@Nullable Cache[] outputGates = new FarmsGate.Cache[0];
    /** One bit per output of the culture the owner's team has not researched, as of the last pass. */
    private int lockedOutputs;
    private boolean mineralLocked;
    private boolean rateLocked;
    /** One bit per upgrade slot whose card the owner's team has not researched. */
    private int lockedCards;
    private boolean gatedTotalsKnown;
    private int gatedGeneration;
    private int gatedSpeed;
    private int gatedKills;
    /** The gates the vat waits on: the mineral's, one per locked card and the rate's; null where none. */
    private final @Nullable Gate[] waitingOn = new Gate[UPGRADES + 2];
    private final @Nullable Gate[] wanted = new Gate[UPGRADES + 2];
    private final Runnable researchWake = this::researchMayHaveChanged;

    public MineralVatBlockEntity(BlockPos pos, BlockState state) {
        super(MineralVatContent.MINERAL_VAT_ENTITY.get(), pos, state);
    }

    /** Whether {@code stack} can go into a mineral vat: a mineral specimen or a crystal seed. */
    public static boolean accepts(ItemStack stack) {
        if (stack.is(BedContent.CRYSTAL_SEED.get())) {
            return true;
        }
        Specimen data = stack.getItem() instanceof SpecimenItem ? SpecimenItem.data(stack) : null;
        return data != null && data.kind() == SpecimenKind.MINERAL;
    }

    /** Whether the vat holds a crystal seed, which grows the crystal of the tank's tier (FM4 item 9). */
    public boolean isSeed() {
        return specimen().is(BedContent.CRYSTAL_SEED.get());
    }

    /** The vat's slots: the specimen ({@link #SPECIMEN}) and the upgrades. */
    public ItemSlots slots() {
        return slots;
    }

    /** The specimen in the vat, possibly empty; live, read only. */
    @Override
    public ItemStack specimen() {
        return slots.stack(SPECIMEN);
    }

    /** Puts one of {@code stack} in when the vat is empty; returns whether it went in. */
    public boolean insert(ItemStack stack) {
        if (!specimen().isEmpty() || slots.unknown(SPECIMEN) || !accepts(stack)) {
            return false;
        }
        setSpecimen(stack.copyWithCount(1));
        return true;
    }

    /** Takes the specimen out; empty when there is none. */
    public ItemStack take() {
        ItemStack taken = specimen().copy();
        if (!taken.isEmpty()) {
            setSpecimen(ItemStack.EMPTY);
        }
        return taken;
    }

    /** Replaces the specimen (one item or empty); for the block, the screen and GameTests. */
    public void setSpecimen(ItemStack stack) {
        if (slots.unknown(SPECIMEN)) {
            slots.discardUnknown(SPECIMEN);
        }
        slots.set(SPECIMEN, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
    }

    /**
     * The specimen's mineral (its target, the living specimen block it was sampled from), or
     * {@link MineralCultures#CRYSTAL_SEED} for a crystal seed, which counts as a mineral of its own; empty without one.
     */
    public Optional<ResourceLocation> mineral() {
        if (isSeed()) {
            return Optional.of(MineralCultures.CRYSTAL_SEED);
        }
        Specimen data = accepts(specimen()) ? SpecimenItem.data(specimen()) : null;
        return data == null ? Optional.empty() : Optional.of(data.target());
    }

    /**
     * What the vat shows growing, in its block and on its panel: the mineral, or for a seed the crystal the tank's tier
     * grows (the seed itself while it grows none); empty without a culture.
     */
    public Optional<ResourceLocation> grows() {
        if (isSeed()) {
            return Optional.of(grownId(culture()));
        }
        return mineral();
    }

    /** The first output of a seed's crystal table, as the crystal it grows; the seed's id for none. */
    private static ResourceLocation grownId(@Nullable MineralCulture crystal) {
        Item item = crystal == null || crystal.outputs().isEmpty() ? null : crystal.outputs().get(0).resolve();
        return item == null ? MineralCultures.CRYSTAL_SEED : BuiltInRegistries.ITEM.getKey(item);
    }

    /** The tier in the lab's tank, or null without a lab, a hub or any medium. */
    private @Nullable MediumTier tankTier() {
        LabNetwork current = lab;
        LabHubBlockEntity hub = current == null || !current.isAlive() ? null : current.hubOrNull();
        return hub == null || hub.storage().tank().amount() <= 0 ? null : hub.storage().mediumTier().orElse(null);
    }

    /**
     * Whether the vat holds something it can grow: a mineral specimen with a culture table, or a crystal seed while any
     * datapack has a crystal table (which one grows depends on the tank).
     */
    public boolean hasCulture() {
        return isSeed() ? MineralCultures.hasCrystals() : culture() != null;
    }

    /**
     * The culture that grows in {@code medium}: a seed's crystal table of exactly that tier, or the specimen's culture
     * whatever the medium (the caller checks {@link #grows(MineralCulture, MediumTier)}); null for none.
     */
    public @Nullable MineralCulture culture(@Nullable MediumTier medium) {
        return isSeed() ? MineralCultures.crystal(medium) : culture();
    }

    /**
     * The culture of the specimen, from the loaded datapacks; null without a mineral specimen or without a table for
     * it. Looked up again after a slot change or a datapack load only. For a crystal seed, the crystal table of the
     * tier in the lab's tank, or null while the tank is empty.
     */
    public @Nullable MineralCulture culture() {
        if (isSeed()) {
            return MineralCultures.crystal(tankTier());
        }
        int generation = MineralCultures.generation();
        if (!cultureKnown || cultureGeneration != generation) {
            cultureKnown = true;
            cultureGeneration = generation;
            Specimen data = accepts(specimen()) ? SpecimenItem.data(specimen()) : null;
            culture = data == null ? null : MineralCultures.get(data.target());
        }
        return culture;
    }

    /** Whether {@code medium} lets the culture grow: at least its tier. False without a medium or a culture. */
    public static boolean grows(MineralCulture culture, @Nullable MediumTier medium) {
        return medium != null && medium.compareTo(culture.medium()) >= 0;
    }

    private void slotChanged(int slot) {
        setChanged();
        if (slot >= UPGRADE_FIRST) {
            ownSharedSlotChanged(slot);
            return;
        }
        numbersKnown = false;
        gatedTotalsKnown = false;
        researchKnown = false;
        if (slot == SPECIMEN) {
            cultureKnown = false;
            nextRoll = -1;
            traitRuns.reset();
            Level at = level;
            if (at instanceof ServerLevel) {
                // The renderer shows the culture; only its mineral goes to clients.
                at.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
                GeneBridges.parentChanged(at, worldPosition);
            }
        }
        changed();
    }

    /**
     * One of this vat's own upgrade or booster slots changed. As its cluster's holder (or alone) every member reads the
     * cards again; a member that is not the holder and got something hands it over at the cluster's next build.
     */
    private void ownSharedSlotChanged(int slot) {
        upgrades.invalidate();
        MineralCluster current = cluster;
        if (current == null || current.isDirty()) {
            sharedSlotsChanged(slot);
        } else if (current.holder() == this) {
            current.sharedChanged(slot);
        } else if (!slots.stack(slot).isEmpty()) {
            current.markDirty();
            changed();
        }
    }

    /**
     * A shared slot of the cluster changed: an upgrade has the lab look again, so a shorter cycle starts now (the
     * running one is kept otherwise); a booster changes nothing the lab or the numbers read.
     */
    void sharedSlotsChanged(int slot) {
        if (slot >= CATALYST) {
            return;
        }
        gatedTotalsKnown = false;
        researchKnown = false;
        changed();
    }

    // ---- cluster

    /**
     * The vat's cluster (FM7 item 6): the mineral vats it touches, directly or through others, as loaded; built afresh
     * here when a vat beside it came or went since. A vat alone is a cluster of one.
     */
    public MineralCluster cluster() {
        MineralCluster current = cluster;
        Level at = level;
        if (current == null || current.isDirty() || (at != null && current.chunksChanged(at))) {
            current = MineralCluster.build(this);
        }
        return current;
    }

    /** The cluster as last built, null before the first; it may be dirty. */
    @Nullable
    MineralCluster clusterOrNull() {
        return cluster;
    }

    /** {@code built} took this vat; called by {@link MineralCluster#build} only. */
    void joinCluster(MineralCluster built) {
        cluster = built;
    }

    /** The cluster was built afresh: its holder and size may be others now. */
    void clusterChanged() {
        gatedTotalsKnown = false;
        researchKnown = false;
        changed();
    }

    /**
     * The upgrade and booster slots this vat runs with: its cluster's shared ones, which are its own when it is alone
     * or the holder. Slot numbers as in {@link #slots()}; the specimen slot there is the holder's, not this vat's.
     */
    public ItemSlots sharedSlots() {
        return cluster().sharedSlots();
    }

    /**
     * The biome tag of the climate card this vat runs with, from its cluster's shared slots ({@link Boosters#climate});
     * null without one. A mineral's output has no biome conditions, so nothing reads it in a roll yet.
     */
    public @Nullable TagKey<Biome> climate() {
        return Boosters.climate(sharedSlots(), CATALYST + Boosters.CLIMATE);
    }

    /** The catalyst this vat runs with, from its cluster's shared slots; empty for none. Live, read only. */
    public ItemStack catalyst() {
        return sharedSlots().stack(CATALYST + Boosters.CATALYST);
    }

    /** The cluster's yield bonus in percent; 0 alone. */
    public int clusterBonusPercent() {
        return cluster().bonusPercent();
    }

    /** Whether any of the vat's own upgrade or booster slots holds something. */
    boolean holdsShared() {
        for (int slot = UPGRADE_FIRST; slot < SIZE; slot++) {
            if (!slots.stack(slot).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** The lab as last set, or null. */
    @Nullable
    LabNetwork labOrNull() {
        return lab;
    }

    @Override
    public void collectCluster(ObjectArrayList<LabSpecimen> out) {
        if (isAlive()) {
            cluster().collect(out);
        }
    }

    /** Something the lab depends on changed: its rolls look again. */
    private void changed() {
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
        refreshLook();
    }

    // ---- lab

    @Override
    public boolean isAlive() {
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
        MineralCluster current = cluster;
        if (current != null) {
            // The holder is picked by placement order.
            current.markDirty();
        }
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

    /** A vat let go of has the tubes beside it look again, so another lab beside it may take it. */
    @Override
    public void setLab(LabNetwork network, boolean joined) {
        if (joined) {
            if (lab != network) {
                lab = network;
                refreshLook();
            }
        } else if (lab == network) {
            lab = null;
            if (level != null && isAlive()) {
                LabTubes.neighbourChanged(level, worldPosition);
                refreshLook();
            }
        }
    }

    /** The lab network the vat belongs to, or empty while none took it. */
    public Optional<LabNetwork> lab() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? Optional.empty() : Optional.of(current);
    }

    @Override
    public boolean readyToRoll(LabPass pass) {
        return !bridgeHold.held() && hasCulture() && refreshResearch(pass.level())
                && (redstone.pulseRunning() || redstone.tryStartRun());
    }

    @Override
    public BridgeHold bridgeHold() {
        return bridgeHold;
    }

    @Override
    public void bridgeHoldChanged() {
        changed();
        // A bridge waiting for this vat (another bridge held it) looks again.
        Level at = level;
        if (at != null) {
            GeneBridges.parentChanged(at, worldPosition);
        }
    }

    /** In Pulse a cycle ends its run, and a waiting pulse starts the next one. */
    @Override
    public boolean continueCycle() {
        if (redstone.mode() != RedstoneMode.PULSE) {
            return true;
        }
        redstone.runEnded();
        return redstone.tryStartRun();
    }

    /** The vat's redstone mode and the signal at it. Server thread. */
    public RedstoneControl redstone() {
        return redstone;
    }

    /**
     * The redstone mode or signal changed whether the vat may run: a vat that stops drops its cycle and starts a fresh
     * one when it may run again; the lab and the panel look again.
     */
    private void redstoneChanged() {
        // In Pulse a run that started keeps its cycle whatever the signal does.
        if (redstone.mode() == RedstoneMode.PULSE ? !redstone.pulseRunning() : !redstone.allowsRun()) {
            setNextRoll(-1);
        }
        changed();
    }

    /** How the vat shows itself: on the server its settings, on a client what it last received. */
    public MachineDisplay display() {
        return display;
    }

    /** Sets how the vat shows itself, from its screen; saves and sends it to clients. Server thread. */
    public void setDisplay(MachineDisplay value) {
        if (value.equals(display)) {
            return;
        }
        display = value;
        setChanged();
        sendUpdate();
    }

    /** The side the vat's front faces: the one that faced the player who placed it. */
    public Direction front() {
        return front;
    }

    /** Takes {@code facing} (horizontal) as the vat's front, when placed; saves and sends it. Server thread. */
    void placedFacing(Direction facing) {
        if (facing.getAxis().isHorizontal() && facing != front) {
            front = facing;
            setChanged();
            sendUpdate();
        }
    }

    /** The player's label for the vat; {@link MachineLabel#NONE} for none. */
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

    private void sendUpdate() {
        Level at = level;
        if (at instanceof ServerLevel) {
            updatesSent++;
            at.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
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
        boosting = rateMode().boosts(boosting, fillPercent, boostAbove, normalBelow);
        return boosting;
    }

    /**
     * Sends the hologram panel's values ({@link MineralPanel}) to clients when they changed; the lab calls it when its
     * state or this vat's cycle changes, so an idle vat does nothing.
     */
    @Override
    public void refreshLook() {
        Level at = level;
        if (!(at instanceof ServerLevel) || !alive) {
            return;
        }
        if (panel.update(this, MineralVatStatus.of(this))) {
            updatesSent++;
            at.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The panel's values a client draws, or null: none received yet, or the vat holds no mineral. */
    public @Nullable MineralPanel shownPanel() {
        return shownPanel;
    }

    /** The server's panel values, as of the last {@link #refreshLook}; for tests. */
    public MineralPanel panel() {
        return panel;
    }

    /** How many updates this block sent to clients for its panel; for tests. */
    public int updatesSent() {
        return updatesSent;
    }

    /** The client renderer's state for this vat; null until the renderer sets it. Client render thread. */
    public @Nullable Object renderData() {
        return renderData;
    }

    /** Keeps the client renderer's state for this vat until the block is removed or unloaded. */
    public void setRenderData(@Nullable Object data) {
        renderData = data;
    }

    @Override
    public int cycleTicks(LabPass pass) {
        return MineralRolls.cycleTicks(this, pass.floorTicks());
    }

    @Override
    public boolean quote(LabPass pass) {
        return MineralRolls.quote(this, pass);
    }

    @Override
    public int successChance(LabPass pass) {
        if (!hasCulture()) {
            return -1;
        }
        return isSeed() ? seedChance() : pass.chanceAt(stability());
    }

    @Override
    public void succeed(LabPass pass) {
        MineralRolls.roll(this, pass);
        // A crystal seed counts as a mineral of its own at tier 1 (owner 2026-12-07); a culture's specimen is the
        // mineral, so nothing is looked up or allocated here.
        if (isSeed()) {
            pass.credit().mineralCycle(pass.level().getServer(), owner, MineralCultures.CRYSTAL_SEED, 1);
        } else {
            MineralCulture grown = culture();
            if (grown != null) {
                pass.credit().mineralCycle(pass.level().getServer(), owner, grown.specimen(),
                        researchLevel(grown.medium()));
            }
        }
        // A tank of another tier changes a seed's crystal without waking the lab: the panel and the block follow here.
        if (isSeed() && !grownId(MineralCultures.crystal(pass.medium())).equals(panel.mineral())) {
            refreshLook();
        }
    }

    // ---- numbers

    /** The research level of a culture needing {@code medium}: basic 1, enriched 2, advanced 3. */
    static int researchLevel(MediumTier medium) {
        return switch (medium) {
            case BASIC -> 1;
            case ENRICHED -> 2;
            case ADVANCED -> 3;
        };
    }

    /**
     * A crystal seed's success chance in basis points: the fixed {@code minerals.crystalSuccessPercent} (owner
     * 2026-12-07), not the specimen curve, since a seed has no stability.
     */
    public static int seedChance() {
        return FarmsServerConfig.mineralsCrystalSuccessPercent() * (SuccessCurve.CERTAIN / 100);
    }

    /** The specimen's stability; a fresh sample's for a crystal seed, 0 without either. */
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
        Specimen data = SpecimenItem.data(specimen());
        // A crystal seed has no values: it runs as a fresh sample does.
        stability = data != null ? data.stability() : isSeed() ? Specimen.MIN_VALUE : 0;
        growth = data == null ? Specimen.MIN_VALUE : data.growth();
        strength = data == null ? Specimen.MIN_VALUE : data.strength();
        gain = data == null ? Specimen.MIN_VALUE : data.gain();
        traits = data == null ? 0 : data.traitMask();
    }

    /** The upgrade slots the vat runs with on Lib's upgrade api: its cluster's shared ones. */
    public UpgradeSlots upgrades() {
        return cluster().holder().upgrades;
    }

    /** Cycle speed in percent of the researched speed cards; 100 for none. */
    public int speedPercent() {
        return gatedTotals() ? gatedSpeed : (int) upgrades().total(VatUpgrades.SPEED);
    }

    /** Rolls per cycle of the researched batch cards; 1 for none. */
    public int kills() {
        return gatedTotals() ? gatedKills : (int) upgrades().total(VatUpgrades.BATCH);
    }

    // ---- filter and rate

    /** The drop filter: outputs it does not pass are discarded. */
    public SlotFilter<ItemKey> filter() {
        return filter;
    }

    /** Replaces the drop filter (the gel vat's shape); the screen's edits. */
    public void setFilter(SlotFilter<ItemKey> value) {
        if (!value.hasShape(GelVat.FILTER_SLOTS, GelVat.FILTER_TAGS)) {
            throw new IllegalArgumentException("A mineral vat filter has the gel vat's shape, got " + value);
        }
        if (!value.equals(filter)) {
            filter = value;
            setChanged();
        }
    }

    /** Whether the filter passes every output, so the pass need not test them. */
    public boolean keepsEveryDrop() {
        return filter.mode() == PortFilter.Mode.DENY && filter.isBlank();
    }

    /** The rate the vat is set to: the pack's locked rate if any, else the player's choice; before research. */
    public RateMode setRate() {
        RateMode locked = FarmsServerConfig.ratesLockedMode().mode();
        return locked != null ? locked : chosenRate;
    }

    /** The rate the vat runs at: Normal while the owner's team has not researched the rate it is set to. */
    public RateMode rateMode() {
        RateMode base = setRate();
        if (base == RateMode.NORMAL) {
            return base;
        }
        ensureResearch();
        return rateLocked ? RateMode.NORMAL : base;
    }

    /** Whether the vat runs Normal although set to another rate, for lack of research. */
    public boolean isRateLocked() {
        if (setRate() == RateMode.NORMAL) {
            return false;
        }
        ensureResearch();
        return rateLocked;
    }

    /** The rate the player chose. */
    public RateMode chosenRate() {
        return chosenRate;
    }

    /** Sets the player's rate from the screen; ignored for a rate the owner's team has not researched. */
    public void setRateMode(RateMode mode) {
        FarmsGate gate = FarmsGates.ofMineralRate(mode);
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
        changed();
    }

    /** Whether the cycles run boosted, as the lab's last pass decided. */
    public boolean isBoosting() {
        return boosting;
    }

    /** Whether the screen shows the numbers boosted: on Boost always, on Auto while the cycles run boosted. */
    public boolean showsBoosted() {
        return switch (rateMode()) {
            case NORMAL -> false;
            case BOOST -> true;
            case AUTO -> boosting;
        };
    }

    /** The filter, rate, display, redstone mode and label the block's item keeps; empty when they are a new vat's. */
    public Optional<VatSettings> settings() {
        VatSettings settings = new VatSettings(filter, chosenRate, display, redstone.mode(), redstone.overflow(),
                label);
        return settings.isDefault() ? Optional.empty() : Optional.of(settings);
    }

    // ---- research

    @Override
    public OwnerRecord ownerRecord() {
        return owner;
    }

    /** Sets who owns the vat, the player who placed it; research is checked for that player's team. */
    public void setOwner(OwnerRecord value) {
        if (!value.equals(owner)) {
            owner = value;
            researchKnown = false;
            stopWaiting();
            setChanged();
            changed();
        }
    }

    /** Whether the owner's team has not researched growing this mineral, as last asked. */
    public boolean isMineralLocked() {
        ensureResearch();
        return mineralLocked;
    }

    /** One bit per upgrade slot whose card the owner's team has not researched, as last asked. */
    public int lockedCards() {
        ensureResearch();
        return lockedCards;
    }

    /** One bit per output of the culture that is not rolled for lack of research, as last asked. */
    public int lockedOutputs() {
        ensureResearch();
        return lockedOutputs;
    }

    /**
     * Asks research again for the mineral, the cards and the rate, for the lab's pass and the screen; a pass that
     * changes nothing compares a few fields and allocates nothing. Returns whether the mineral may grow.
     */
    public boolean refreshResearch(ServerLevel at) {
        int generation = FarmsServerConfig.generation();
        int cultures = MineralCultures.generation();
        if (!researchKnown || researchGeneration != generation || gatesCultureGeneration != cultures) {
            researchKnown = true;
            researchGeneration = generation;
            gatesCultureGeneration = cultures;
            resolveGates();
        }
        FarmsGate.Cache mineral = mineralGate;
        boolean locked = mineral != null && !mineral.test(at, owner);
        wanted[0] = locked && mineral != null ? mineral.gate().deciding(at.getServer()) : null;
        int cards = 0;
        for (int i = 0; i < UPGRADES; i++) {
            FarmsGate.Cache card = cardGates[i];
            if (card != null && !card.test(at, owner)) {
                cards |= 1 << i;
                wanted[i + 1] = card.gate().deciding(at.getServer());
            } else {
                wanted[i + 1] = null;
            }
        }
        int outputs = 0;
        FarmsGate.@Nullable Cache[] perOutput = outputGates;
        for (int i = 0; i < perOutput.length; i++) {
            FarmsGate.Cache output = perOutput[i];
            if (output != null && !output.test(at, owner)) {
                outputs |= 1 << i;
            }
        }
        lockedOutputs = outputs;
        FarmsGate.Cache rate = rateGate;
        boolean rateOff = rate != null && !rate.test(at, owner);
        wanted[UPGRADES + 1] = rateOff && rate != null ? rate.gate().deciding(at.getServer()) : null;
        if (rateOff != rateLocked) {
            rateLocked = rateOff;
            // The running cycle was timed at the other rate: the next pass starts a fresh one.
            setNextRoll(-1);
        }
        if (locked && !mineralLocked) {
            setNextRoll(-1);
        }
        mineralLocked = locked;
        if (cards != lockedCards) {
            lockedCards = cards;
            gatedTotalsKnown = false;
        }
        waitOn();
        return !locked;
    }

    private void ensureResearch() {
        if (!researchKnown && level instanceof ServerLevel server) {
            refreshResearch(server);
        }
    }

    // Gates are one object per unlock id.
    @SuppressWarnings("ReferenceEquality")
    private void resolveGates() {
        // A crystal seed needs no Containment cell (owner 2026-12-07); its crystal tables have no gated outputs.
        MineralCulture grown = isSeed() ? null : culture();
        FarmsGate ofMineral = grown == null ? null : FarmsGates.ofMineralMedium(grown.medium());
        FarmsGate.Cache mineral = mineralGate;
        if (ofMineral == null) {
            mineralGate = null;
        } else if (mineral == null || mineral.gate() != ofMineral) {
            mineralGate = ofMineral.cache();
        }
        List<MineralOutput> outputs = grown == null ? List.of() : grown.outputs();
        FarmsGate.@Nullable Cache[] perOutput = outputGates.length == outputs.size()
                ? outputGates
                : new FarmsGate.Cache[outputs.size()];
        for (int i = 0; i < perOutput.length; i++) {
            ResourceLocation unlock = outputs.get(i).research().orElse(null);
            FarmsGate ofOutput = unlock == null ? null : FarmsGates.ofUnlock(unlock);
            FarmsGate.Cache cache = perOutput[i];
            if (ofOutput == null) {
                perOutput[i] = null;
            } else if (cache == null || cache.gate() != ofOutput) {
                perOutput[i] = ofOutput.cache();
            }
        }
        outputGates = perOutput;
        FarmsGate ofRate = FarmsGates.ofMineralRate(setRate());
        FarmsGate.Cache rate = rateGate;
        if (ofRate == null) {
            rateGate = null;
        } else if (rate == null || rate.gate() != ofRate) {
            rateGate = ofRate.cache();
        }
        ItemSlots shared = sharedSlots();
        for (int i = 0; i < UPGRADES; i++) {
            FarmsGate ofCard = shared.stack(UPGRADE_FIRST + i).getItem() instanceof VatUpgradeItem card
                    ? FarmsGates.ofMineralCard(card.kind(), card.tier())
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
        ItemSlots shared = sharedSlots();
        for (int i = 0; i < UPGRADES; i++) {
            ItemStack stack = shared.stack(UPGRADE_FIRST + i);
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
        changed();
    }

    // ---- life cycle

    /** The placing player owns the vat; the placed item's contents and settings were loaded before. */
    void placedBy(OwnerRecord placer) {
        if (!owner.isOwned()) {
            setOwner(placer);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        alive = true;
        if (level instanceof ServerLevel server) {
            if (placedAt < 0) {
                placedAt = server.getGameTime();
                setChanged();
            }
            redstone.start(server, worldPosition);
            // A vat loaded after the tubes beside it (its chunk, or a reload) joins their lab, and a bridge beside it
            // finds it.
            LabTubes.neighbourChanged(server, worldPosition);
            GeneBridges.parentChanged(server, worldPosition);
            // The vats beside it build their cluster again, with this one.
            MineralCluster.blockChanged(server, worldPosition, cluster);
        }
    }

    @Override
    public void setRemoved() {
        renderData = null;
        leave();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        leave();
        super.onChunkUnloaded();
    }

    /** The block is gone or unloading: it stops waiting on research and its lab looks again. */
    private void leave() {
        alive = false;
        Level at = level;
        if (at instanceof ServerLevel server) {
            // The rest of its cluster builds again without it, and their labs look at their tubes again.
            MineralCluster.blockChanged(server, worldPosition, cluster);
        }
        cluster = null;
        stopWaiting();
        researchKnown = false;
        LabNetwork current = lab;
        lab = null;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
    }

    /** Whether the vat holds nothing worth keeping on its dropped item: no items and a new vat's settings. */
    public boolean isPristine() {
        for (int slot = 0; slot < SIZE; slot++) {
            if (!slots.stack(slot).isEmpty() || slots.unknown(slot)) {
                return false;
            }
        }
        return slots.overflow().isEmpty() && settings().isEmpty();
    }

    /** The vat's item with what it holds, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /**
     * Puts the specimen, the cards, the filter and the rate on {@code stack} (its block entity data); nothing for a
     * pristine vat. The cycle, the owner and the place in the lab's order stay behind.
     */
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
        if (!filter.equals(GelVat.NO_FILTER)) {
            out.store(FILTER, FILTER_CODEC, filter);
        }
        if (chosenRate != RateMode.NORMAL) {
            out.putString(RATE_MODE, chosenRate.name().toLowerCase(Locale.ROOT));
        }
        if (!display.isDefault()) {
            out.store(DISPLAY, MachineDisplay.CODEC, display);
        }
        redstone.save(SaveViews.output(out.child(REDSTONE)));
        if (!label.isEmpty()) {
            out.store(LABEL, MachineLabel.CODEC, label);
        }
    }

    /** What to draw in the vat, from the last update on a client; the server reads {@link #grows()}. */
    public Optional<ResourceLocation> shownMineral() {
        return Optional.ofNullable(shown);
    }

    /**
     * What grows ({@link #grows()}), the panel, the display and the front only; the vat's state stays on the server.
     */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (!display.isDefault()) {
            CompoundTag shownDisplay = new CompoundTag();
            display.write(shownDisplay);
            tag.put(DISPLAY, shownDisplay);
        }
        if (front != Direction.NORTH) {
            tag.putByte(FRONT, (byte) front.get3DDataValue());
        }
        grows().ifPresent(id -> tag.putString(SHOWN, id.toString()));
        if (mineral().isPresent()) {
            // The first update of a vat that never ran has no panel yet.
            panel.update(this, MineralVatStatus.of(this));
            CompoundTag values = new CompoundTag();
            panel.write(values);
            tag.put(PANEL, values);
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        shown = tag.contains(SHOWN) ? ResourceLocation.tryParse(tag.getString(SHOWN)) : null;
        shownPanel = shown != null && tag.contains(PANEL) ? MineralPanel.read(tag.getCompound(PANEL)) : null;
        display = tag.contains(DISPLAY) ? MachineDisplay.read(tag.getCompound(DISPLAY)) : MachineDisplay.DEFAULT;
        front = readFront(tag.getByte(FRONT));
    }

    private static Direction readFront(int value) {
        Direction read = Direction.from3DDataValue(value);
        return read.getAxis().isHorizontal() ? read : Direction.NORTH;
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
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), registries, tag);
        saveContents(out);
        if (nextRoll >= 0) {
            out.putLong(NEXT_ROLL, nextRoll);
        }
        traitRuns.save(tag);
        if (boosting) {
            out.putBoolean(BOOSTING, true);
        }
        if (placedAt >= 0) {
            out.putLong(PLACED_AT, placedAt);
        }
        if (owner.isOwned()) {
            out.store(OWNER, UUIDUtil.CODEC, owner.owner());
        }
        if (front != Direction.NORTH) {
            out.putInt(FRONT, front.get3DDataValue());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ValueInput in = TagValueInput.create(PortSaving.reporter(this), registries, tag);
        in.child(ITEMS).map(SaveViews::input).ifPresent(slots::load);
        filter = in.read(FILTER, FILTER_CODEC).orElse(GelVat.NO_FILTER);
        chosenRate = parseRate(Nbt.getStringOr(in, RATE_MODE, ""));
        display = in.read(DISPLAY, MachineDisplay.CODEC).orElse(MachineDisplay.DEFAULT);
        in.child(REDSTONE).map(SaveViews::input).ifPresent(redstone::load);
        label = in.read(LABEL, MachineLabel.CODEC).orElse(MachineLabel.NONE);
        front = readFront(Nbt.getIntOr(in, FRONT, Direction.NORTH.get3DDataValue()));
        // Read after the slots, whose load starts a fresh cycle.
        nextRoll = Nbt.getLongOr(in, NEXT_ROLL, -1);
        traitRuns.load(tag);
        boosting = Nbt.getBooleanOr(in, BOOSTING, false);
        long savedAt = Nbt.getLongOr(in, PLACED_AT, -1);
        if (savedAt >= 0) {
            placedAt = savedAt;
        }
        OwnerRecord saved = in.read(OWNER, UUIDUtil.CODEC).map(GelVat::ownedBy).orElse(OwnerRecord.UNOWNED);
        if (saved.isOwned() || !owner.isOwned()) {
            owner = saved;
        }
        cultureKnown = false;
        numbersKnown = false;
        upgrades.invalidate();
        gatedTotalsKnown = false;
        researchKnown = false;
        MineralCluster current = cluster;
        if (current != null) {
            current.markDirty();
        }
    }

    private static RateMode parseRate(String name) {
        for (RateMode mode : RateMode.values()) {
            if (mode.name().equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return RateMode.NORMAL;
    }
}
