package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.lib.api.save.SaveViews;
import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Waiters;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat (Farms PRD 5.3): a specimen block with a screen ({@link VatMenu}) that holds one mob specimen, four
 * upgrade slots, a drop filter and a rate ({@link RateMode}). It never ticks and does no work itself: beside a lab tube
 * it joins that lab ({@link LabNetwork}), whose rolls task rolls the specimen's mob loot table once per cycle and puts
 * the drops the filter passes into the lab hub's output; the drops it does not pass are discarded (PRD 9), and the
 * cycle costs the same either way. A vat beside two lab networks belongs to the first that took it. Server thread only.
 * <p>
 * Research (Farms PRD 5.4, 6) is checked for the team of the player who placed the vat ({@link #ownerRecord()}): a
 * specimen whose danger class the team has not researched pauses the vat, which then waits on Lib's {@link Waiters}
 * until the team completes it, and an upgrade card the team has not researched counts nothing. The lab asks once per
 * pass ({@link #refreshResearch}); the answers are kept in {@link FarmsGate.Cache}s, so asking allocates nothing. A vat
 * nobody placed has no team and passes only with research off.
 */
public final class GelVatBlockEntity extends BlockEntity implements Owned {
    /** The specimen slot. */
    public static final int SPECIMEN = 0;
    /** The first of the upgrade slots. */
    public static final int UPGRADE_FIRST = 1;
    /** Upgrade slots per vat (FM2 decision, 2026-11-29). */
    public static final int UPGRADES = 4;
    /** All slots. */
    public static final int SIZE = UPGRADE_FIRST + UPGRADES;
    /** Ghost slots of the drop filter. */
    public static final int FILTER_SLOTS = 8;
    /** Tag slots of the drop filter. */
    public static final int FILTER_TAGS = 4;
    /**
     * The slots' shape, from which a client menu builds its empty copy too: one specimen, and upgrade slots that take
     * one gel vat upgrade card each ({@link VatUpgrades#SLOTS}).
     */
    public static final ItemSlots.Builder SHAPE = ItemSlots.builder(SIZE)
            .input(SPECIMEN, SPECIMEN + 1, GelVatBlockEntity::accepts).limit(SPECIMEN, SPECIMEN + 1, 1)
            .input(UPGRADE_FIRST, SIZE, VatUpgrades.SLOTS::accepts).limit(UPGRADE_FIRST, SIZE, 1);
    /** A new vat's filter: an empty deny list, which passes every drop. */
    public static final SlotFilter<ItemKey> NO_FILTER = SlotFilter.items(FILTER_SLOTS, FILTER_TAGS);

    private static final Codec<SlotFilter<ItemKey>> FILTER_CODEC = SlotFilter.codec(ResourceTypes.ITEM, FILTER_SLOTS,
            FILTER_TAGS);
    private static final String ITEMS = "items";
    private static final String FILTER = "filter";
    /** FM1's save of the specimen, before the vat had slots; read once and saved as a slot. */
    private static final String LEGACY_SPECIMEN = "specimen";
    private static final String NEXT_ROLL = "next_roll";
    private static final String RATE_MODE = "rate_mode";
    private static final String BOOSTING = "boosting";
    private static final String PLACED_AT = "placed_at";
    /** The placing player's UUID; the same key and form as the owner FM2's first builds saved. */
    private static final String OWNER = "owner";

    private final ItemSlots slots = SHAPE.build(this::slotChanged);
    /** The upgrade slots' totals, summed again after a slot change, a load or a config reload. */
    private final UpgradeSlots upgrades = VatUpgrades.SLOTS.over(slots, UPGRADE_FIRST);
    private SlotFilter<ItemKey> filter = NO_FILTER;
    private @Nullable LabNetwork lab;
    /**
     * The never-spawned mob the vat rolls loot as (the loot context's killed entity), made on the first roll and
     * dropped when the specimen changes; null before that.
     */
    private @Nullable Entity rollEntity;
    /**
     * Whether {@link #rollEntity} was looked up for the current specimen, so a mob that cannot be made is not retried.
     */
    private boolean rollEntityKnown;
    /**
     * Game time of the specimen's next roll, or -1 before its first cycle starts. Saved with the vat so a reload goes
     * on mid-cycle, but never put on the vat's dropped item: a placed vat starts a fresh cycle.
     */
    private long nextRoll = -1;
    /** The rate the player chose; {@link #rateMode()} is the one the vat runs at. */
    private RateMode chosenRate = RateMode.NORMAL;
    /**
     * Whether the vat's current cycle runs boosted, as the lab decided when it started; saved with the cycle (and, like
     * it, not put on the dropped item), so a reload pays the rate the cycle ran at.
     */
    private boolean boosting;
    /** Game time the vat was first loaded, saved, so a lab's vats keep their order; -1 until then. */
    private long placedAt = -1;
    /**
     * Whether {@link #growth} and {@link #strength} were read from the specimen since it last changed; the lab reads
     * them every pass, so they are kept.
     */
    private boolean numbersKnown;
    private int growth = Specimen.MIN_VALUE;
    private int strength = Specimen.MIN_VALUE;
    /**
     * Who placed the vat. {@code setPlacedBy} takes any player, so a FakePlayer or block placer owns the vat it places;
     * a vat placed by a dispenser or {@code /setblock} has no owner and stays locked while research is on.
     */
    private OwnerRecord owner = OwnerRecord.UNOWNED;
    /** Whether the fields below were set since the slots, the owner or the vat's level last changed. */
    private boolean researchKnown;
    /** The gate of the specimen's danger class; null when the class needs no research or there is no specimen. */
    private FarmsGate.@Nullable Cache classGate;
    /** The gate of the card in each upgrade slot; null for a slot without a card that needs research. */
    private final FarmsGate.@Nullable Cache[] cardGates = new FarmsGate.Cache[UPGRADES];
    private boolean classLocked;
    /** The gate of the rate the vat is set to (the pack's locked one, else the player's); null for Normal. */
    private FarmsGate.@Nullable Cache rateGate;
    /** Whether the owner's team has not researched the rate the vat is set to: it runs Normal then. */
    private boolean rateLocked;
    /** Whether the owner's team has not researched the experience store: the vat's kills store none. */
    private boolean xpLocked;
    private final FarmsGate.Cache xpGate = FarmsGates.XP_STORE.cache();
    /** The config generation the rate gate was resolved for, since a pack may lock another rate. */
    private int rateGeneration;
    /** One bit per upgrade slot whose card the owner's team has not researched. */
    private int lockedCards;
    /** The totals of the cards that are not locked, summed while {@link #lockedCards} is not 0. */
    private boolean gatedTotalsKnown;
    private int gatedGeneration;
    private int gatedSpeed;
    private int gatedKills;
    private int gatedPlayerKill;
    /**
     * The gates the vat waits on with {@link Waiters}: the class's, one per locked card, the rate's and the experience
     * store's; null where none.
     */
    private final @Nullable Gate[] waitingOn = new Gate[UPGRADES + 3];
    private final @Nullable Gate[] wanted = new Gate[UPGRADES + 3];
    private final Runnable researchWake = this::researchMayHaveChanged;

    public GelVatBlockEntity(BlockPos pos, BlockState state) {
        super(FarmsContent.GEL_VAT_ENTITY.get(), pos, state);
    }

    /** The vat's slots: the specimen ({@link #SPECIMEN}) and the upgrades. */
    public ItemSlots slots() {
        return slots;
    }

    /** The specimen in the vat, possibly empty; live, read only. */
    public ItemStack specimen() {
        return slots.stack(SPECIMEN);
    }

    /**
     * Whether {@code stack} can go into a vat: a specimen item of a mob that exists and is not a boss
     * ({@code c:bosses}), as the sampler takes them.
     */
    public static boolean accepts(ItemStack stack) {
        return mobType(stack).isPresent();
    }

    /** Puts one of {@code stack} in when the vat is empty and takes it; returns whether it went in. */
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

    /** Replaces the specimen (one item or empty) and tells the lab; for the block, loading and GameTests. */
    public void setSpecimen(ItemStack stack) {
        if (slots.unknown(SPECIMEN)) {
            slots.discardUnknown(SPECIMEN);
        }
        slots.set(SPECIMEN, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
    }

    private void slotChanged(int slot) {
        setChanged();
        numbersKnown = false;
        upgrades.invalidate();
        researchKnown = false;
        if (slot != SPECIMEN) {
            // An upgrade changed: the lab looks again, so a shorter cycle starts now; the running cycle is kept
            // otherwise and pays the upgrades in the vat when it ends.
            if (slot >= UPGRADE_FIRST) {
                LabNetwork current = lab;
                if (current != null && current.isAlive()) {
                    current.vatChanged();
                }
            }
            return;
        }
        rollEntity = null;
        rollEntityKnown = false;
        nextRoll = -1;
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
    }

    /** Game time the vat was first loaded; -1 before. Orders a lab's vats. */
    public long placedAt() {
        return placedAt;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            if (placedAt < 0) {
                placedAt = server.getGameTime();
                setChanged();
            }
        }
    }

    /** The drop filter: drops it does not pass are discarded. */
    public SlotFilter<ItemKey> filter() {
        return filter;
    }

    /** Replaces the drop filter (one of {@link #FILTER_SLOTS} and {@link #FILTER_TAGS}); the screen's edits. */
    public void setFilter(SlotFilter<ItemKey> value) {
        if (!value.hasShape(FILTER_SLOTS, FILTER_TAGS)) {
            throw new IllegalArgumentException(
                    "A gel vat filter has " + FILTER_SLOTS + " slots and " + FILTER_TAGS + " tags, got " + value);
        }
        if (!value.equals(filter)) {
            filter = value;
            setChanged();
        }
    }

    /** Whether the filter passes every drop (an empty deny list), so the lab need not test drops at all. */
    public boolean keepsEveryDrop() {
        return filter.mode() == PortFilter.Mode.DENY && filter.isBlank();
    }

    /**
     * The mob whose loot the vat rolls, made once per specimen and never added to the level, at the vat's position;
     * null when the vat is empty or the specimen's mob cannot be made (removed mod, disabled feature).
     */
    public @Nullable Entity rollEntity(ServerLevel level) {
        if (rollEntityKnown) {
            return rollEntity;
        }
        rollEntityKnown = true;
        EntityType<?> type = mobType(specimen()).orElse(null);
        Entity made = type == null ? null : type.create(level);
        if (made != null) {
            made.setPos(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        }
        rollEntity = made;
        return made;
    }

    /** The danger class of the specimen's mob; null for an empty vat or a mob that cannot be rolled. */
    public @Nullable DangerClass dangerClass() {
        if (!(level instanceof ServerLevel server)) {
            return null;
        }
        Entity mob = rollEntity(server);
        return mob == null ? null : DangerClasses.classOf(mob.getType());
    }

    /** The specimen's generation, 0 for an empty vat. */
    public int generation() {
        Specimen data = SpecimenItem.data(specimen());
        return data == null ? 0 : data.generation();
    }

    /** The vat's upgrade slots on Lib's upgrade api, with their cached totals. */
    public UpgradeSlots upgrades() {
        return upgrades;
    }

    /**
     * Cycle speed in percent of the speed upgrades in the vat's slots, stacked by bonus; 100 for none. Like the kills
     * and the player-kill chance, without the cards the owner's team has not researched.
     */
    public int speedPercent() {
        return gatedTotals() ? gatedSpeed : (int) upgrades.total(VatUpgrades.SPEED);
    }

    /** Kills per cycle of the batch upgrades in the vat's slots, added up; 1 for none. */
    public int kills() {
        return gatedTotals() ? gatedKills : (int) upgrades.total(VatUpgrades.BATCH);
    }

    /**
     * Chance in percent per kill of each player-kill drop, from the player-kill upgrades in the vat's slots; 0 for
     * none.
     */
    public int playerKillPercent() {
        return gatedTotals() ? gatedPlayerKill : (int) upgrades.total(VatUpgrades.PLAYER_KILL);
    }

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
            LabNetwork current = lab;
            if (current != null && current.isAlive()) {
                current.vatChanged();
            }
        }
    }

    /**
     * Asks research again for the specimen's danger class and the cards in the upgrade slots, for the lab's pass and
     * the screen; a pass that changes nothing compares a few fields per gated card and allocates nothing. A vat whose
     * class or card is locked waits on {@link Waiters} and has its lab look again when the team may have the unlock.
     * Returns whether the specimen's class is researched (true without a specimen).
     */
    public boolean refreshResearch(ServerLevel level) {
        int generation = FarmsServerConfig.generation();
        if (!researchKnown || rateGeneration != generation) {
            researchKnown = true;
            rateGeneration = generation;
            resolveGates();
        }
        FarmsGate.Cache danger = classGate;
        boolean locked = danger != null && !danger.test(level, owner);
        int cards = 0;
        wanted[0] = locked && danger != null ? danger.gate().deciding(level.getServer()) : null;
        for (int i = 0; i < UPGRADES; i++) {
            FarmsGate.Cache card = cardGates[i];
            if (card != null && !card.test(level, owner)) {
                cards |= 1 << i;
                wanted[i + 1] = card.gate().deciding(level.getServer());
            } else {
                wanted[i + 1] = null;
            }
        }
        FarmsGate.Cache rate = rateGate;
        boolean rateOff = rate != null && !rate.test(level, owner);
        wanted[UPGRADES + 1] = rateOff && rate != null ? rate.gate().deciding(level.getServer()) : null;
        boolean noXp = !xpGate.test(level, owner);
        wanted[UPGRADES + 2] = noXp ? xpGate.gate().deciding(level.getServer()) : null;
        xpLocked = noXp;
        if (rateOff != rateLocked) {
            rateLocked = rateOff;
            // The running cycle was timed at the other rate: the next pass starts a fresh one.
            setNextRoll(-1);
        }
        if (locked && !classLocked) {
            // A cycle that was running is dropped: once researched, the specimen starts a fresh one.
            setNextRoll(-1);
        }
        classLocked = locked;
        if (cards != lockedCards) {
            lockedCards = cards;
            gatedTotalsKnown = false;
        }
        waitOn();
        return !locked;
    }

    /** Whether the owner's team has not researched the specimen's danger class, as last asked. */
    public boolean isClassLocked() {
        ensureResearch();
        return classLocked;
    }

    /**
     * One bit per upgrade slot (bit 0 is the first) whose card the owner's team has not researched, as last asked; such
     * a card counts nothing.
     */
    public int lockedCards() {
        ensureResearch();
        return lockedCards;
    }

    /** Asks research when the slots or the owner changed since the last time; between passes nothing else does. */
    private void ensureResearch() {
        if (!researchKnown && level instanceof ServerLevel server) {
            refreshResearch(server);
        }
    }

    /** Picks the gates of the specimen's class and of each slot's card. */
    // Gates are one object per unlock id.
    @SuppressWarnings("ReferenceEquality")
    private void resolveGates() {
        DangerClass danger = dangerClass();
        FarmsGate ofClass = danger == null ? null : FarmsGates.ofClass(danger);
        FarmsGate.Cache current = classGate;
        if (ofClass == null) {
            classGate = null;
        } else if (current == null || current.gate() != ofClass) {
            classGate = ofClass.cache();
        }
        FarmsGate ofRate = FarmsGates.ofRate(setRate());
        FarmsGate.Cache rate = rateGate;
        if (ofRate == null) {
            rateGate = null;
        } else if (rate == null || rate.gate() != ofRate) {
            rateGate = ofRate.cache();
        }
        for (int i = 0; i < UPGRADES; i++) {
            FarmsGate ofCard = slots.stack(UPGRADE_FIRST + i).getItem() instanceof VatUpgradeItem card
                    ? FarmsGates.ofCard(card.kind(), card.tier())
                    : null;
            FarmsGate.Cache cache = cardGates[i];
            if (ofCard == null) {
                cardGates[i] = null;
            } else if (cache == null || cache.gate() != ofCard) {
                cardGates[i] = ofCard.cache();
            }
        }
    }

    /**
     * Whether a card is locked, so the totals are the vat's own sums over the other cards instead of the upgrade
     * slots'; sums them again after a change of the locked cards or the config.
     */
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
            gatedPlayerKill = (int) gatedTotal(VatUpgrades.PLAYER_KILL);
        }
        return true;
    }

    /** {@code kind}'s total over the cards that are not locked, as Lib's upgrade slots sum it. */
    // Kinds are one object each.
    @SuppressWarnings("ReferenceEquality")
    private long gatedTotal(UpgradeKind kind) {
        long sum = 0;
        int cards = 0;
        for (int i = 0; i < UPGRADES; i++) {
            ItemStack stack = slots.stack(UPGRADE_FIRST + i);
            if ((lockedCards & 1 << i) == 0 && VatUpgrades.SLOTS.accepts(stack)
                    && stack.getItem() instanceof VatUpgradeItem card && card.upgradeKind() == kind) {
                sum += kind.contribution(card.upgradeValue(), 1);
                cards++;
            }
        }
        return kind.total(sum, cards);
    }

    /** Waits on every gate in {@link #wanted} and on no other; unchanged gates cost a few comparisons. */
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
        // Lib keys a wait by gate and device, so two slots with the same gate share one entry: redo them all.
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

    /** Lib woke the vat: its team may have the unlock now, so the lab looks again. */
    private void researchMayHaveChanged() {
        stopWaiting();
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
    }

    /** The specimen's Growth, {@link Specimen#MIN_VALUE} for an empty vat. */
    public int growth() {
        readNumbers();
        return growth;
    }

    /** The specimen's Strength, {@link Specimen#MIN_VALUE} for an empty vat. */
    public int strength() {
        readNumbers();
        return strength;
    }

    /** Reads the specimen's values, once after each slot change. */
    private void readNumbers() {
        if (numbersKnown) {
            return;
        }
        numbersKnown = true;
        Specimen data = SpecimenItem.data(specimen());
        growth = data == null ? Specimen.MIN_VALUE : data.growth();
        strength = data == null ? Specimen.MIN_VALUE : data.strength();
    }

    /** The saved rate {@code name}; Normal for none or an unknown name. */
    private static RateMode parseRate(String name) {
        for (RateMode mode : RateMode.values()) {
            if (mode.name().equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return RateMode.NORMAL;
    }

    private static Optional<EntityType<?>> mobType(ItemStack stack) {
        if (!(stack.getItem() instanceof SpecimenItem)) {
            return Optional.empty();
        }
        Specimen data = SpecimenItem.data(stack);
        if (data == null || data.kind() != SpecimenKind.MOB) {
            return Optional.empty();
        }
        return BuiltInRegistries.ENTITY_TYPE.getOptional(data.target())
                .filter(type -> !type.builtInRegistryHolder().is(SamplerItem.BOSSES));
    }

    /**
     * The rate the vat runs at: the pack's locked rate ({@code rates.lockedMode}) if one is set, else the player's
     * choice.
     */
    public RateMode rateMode() {
        RateMode base = setRate();
        if (base == RateMode.NORMAL) {
            return base;
        }
        ensureResearch();
        return rateLocked ? RateMode.NORMAL : base;
    }

    /** The rate the vat is set to, the pack's locked one if any, else the player's choice; before research. */
    public RateMode setRate() {
        RateMode locked = FarmsServerConfig.ratesLockedMode().mode();
        return locked != null ? locked : chosenRate;
    }

    /**
     * Whether the vat runs Normal although it is set to another rate, because the owner's team has not researched it;
     * as last asked.
     */
    public boolean isRateLocked() {
        if (setRate() == RateMode.NORMAL) {
            return false;
        }
        ensureResearch();
        return rateLocked;
    }

    /**
     * Whether the vat's kills store experience in the hub: the owner's team has researched the store; as last asked.
     */
    public boolean storesXp() {
        ensureResearch();
        return !xpLocked;
    }

    /** The rate the player chose, which a locked rate overrides. */
    public RateMode chosenRate() {
        return chosenRate;
    }

    /**
     * Sets the player's rate, from the screen's switch; the lab takes it at its next pass. Ignored while a pack locks
     * the rate (the switch is hidden then), and for a rate the owner's team has not researched.
     */
    public void setRateMode(RateMode mode) {
        FarmsGate gate = FarmsGates.ofRate(mode);
        if (mode != chosenRate && gate != null && level instanceof ServerLevel server && !gate.test(server, owner)) {
            return;
        }
        setChosenRate(mode);
    }

    /**
     * Sets the saved rate without asking research, for the dev showcase and tests; the vat runs it only once the
     * owner's team has researched it ({@link #rateMode()}).
     */
    public void setChosenRate(RateMode mode) {
        if (mode == chosenRate || FarmsServerConfig.ratesLockedMode() != RateLock.OFF) {
            return;
        }
        chosenRate = mode;
        researchKnown = false;
        setChanged();
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
    }

    /** Whether the vat's cycles run boosted, as the lab's last pass decided. */
    public boolean isBoosting() {
        return boosting;
    }

    /**
     * Decides whether the next cycle runs boosted, from {@link #rateMode()} and the hub tank's fill in percent (Auto
     * keeps its last rate between the thresholds); called by the lab's pass only, so the rate never changes between
     * passes. Returns the decision.
     */
    public boolean updateBoost(int fillPercent, int boostAbove, int normalBelow) {
        boosting = rateMode().boosts(boosting, fillPercent, boostAbove, normalBelow);
        return boosting;
    }

    /** Game time of the specimen's next roll, or -1 before its first cycle; for the lab's rolls. */
    public long nextRoll() {
        return nextRoll;
    }

    /** Sets the next roll's game time (-1: no cycle yet); called by the lab's rolls and GameTests only. */
    public void setNextRoll(long gameTime) {
        long value = Math.max(-1, gameTime);
        if (value != nextRoll) {
            nextRoll = value;
            setChanged();
        }
    }

    /** The lab network the vat belongs to, or empty while none took it. */
    public Optional<LabNetwork> lab() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? Optional.empty() : Optional.of(current);
    }

    /** Whether {@code network} may take the vat: it belongs to no other live lab. */
    public boolean isFreeFor(LabNetwork network) {
        LabNetwork current = lab;
        return current == null || current == network || !current.isAlive();
    }

    /**
     * {@code network} found the vat beside its tubes ({@code joined}) or no longer does; a vat let go of has the tubes
     * beside it look again, so another lab beside it may take it. Called by the lab only.
     */
    public void setLab(LabNetwork network, boolean joined) {
        if (joined) {
            lab = network;
        } else if (lab == network) {
            lab = null;
            if (level != null && !isRemoved()) {
                LabTubes.neighbourChanged(level, worldPosition);
            }
        }
    }

    /** Whether the vat holds nothing worth keeping on its dropped item: no item in a slot and the default filter. */
    public boolean isPristine() {
        for (int slot = 0; slot < SIZE; slot++) {
            if (!slots.stack(slot).isEmpty() || slots.unknown(slot)) {
                return false;
            }
        }
        return slots.overflow().isEmpty() && filter.equals(NO_FILTER) && chosenRate == RateMode.NORMAL;
    }

    /** The vat's item with its contents and settings, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /** Puts the slots and the filter on {@code stack} (its block entity data); nothing for a pristine vat. */
    public void writeContents(ItemStack stack, HolderLookup.Provider registries) {
        if (!isPristine()) {
            CompoundTag data = saveCustomOnly(registries);
            // A placed vat starts a fresh cycle, so breaking and placing it never makes a roll due early.
            data.remove(NEXT_ROLL);
            data.remove(BOOSTING);
            // A placed vat is a new vat: its place in a lab's order starts when it loads.
            data.remove(PLACED_AT);
            // And it belongs to whoever places it.
            data.remove(OWNER);
            stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), data));
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        stopWaiting();
        researchKnown = false;
        // The lab finds the vat gone when its tubes look again; its rolls skip a removed vat until then.
        lab = null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), portRegistries, tag);
        super.saveAdditional(tag, portRegistries);
        slots.save(SaveViews.output(out.child(ITEMS)));
        if (!filter.equals(NO_FILTER)) {
            out.store(FILTER, FILTER_CODEC, filter);
        }
        if (nextRoll >= 0) {
            out.putLong(NEXT_ROLL, nextRoll);
        }
        if (boosting) {
            out.putBoolean(BOOSTING, true);
        }
        if (placedAt >= 0) {
            out.putLong(PLACED_AT, placedAt);
        }
        if (owner.isOwned()) {
            out.store(OWNER, UUIDUtil.CODEC, owner.owner());
        }
        if (chosenRate != RateMode.NORMAL) {
            out.putString(RATE_MODE, chosenRate.name().toLowerCase(Locale.ROOT));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueInput in = TagValueInput.create(PortSaving.reporter(this), portRegistries, tag);
        super.loadAdditional(tag, portRegistries);
        in.child(ITEMS).map(SaveViews::input).ifPresent(slots::load);
        if (specimen().isEmpty() && !slots.unknown(SPECIMEN)) {
            in.read(LEGACY_SPECIMEN, ItemStack.CODEC).ifPresent(stack -> slots.set(SPECIMEN, stack));
        }
        filter = in.read(FILTER, FILTER_CODEC).orElse(NO_FILTER);
        nextRoll = Nbt.getLongOr(in, NEXT_ROLL, -1);
        chosenRate = parseRate(Nbt.getStringOr(in, RATE_MODE, ""));
        boosting = Nbt.getBooleanOr(in, BOOSTING, false);
        long savedAt = Nbt.getLongOr(in, PLACED_AT, -1);
        if (savedAt >= 0) {
            placedAt = savedAt;
        }
        owner = in.read(OWNER, UUIDUtil.CODEC).map(GelVatBlockEntity::ownedBy).orElse(OwnerRecord.UNOWNED);
        rollEntity = null;
        rollEntityKnown = false;
        numbersKnown = false;
        upgrades.invalidate();
        researchKnown = false;
    }

    /** The record of a vat placed by {@code player}; only the UUID is saved, since research asks for nothing else. */
    public static OwnerRecord ownedBy(UUID player) {
        return new OwnerRecord(player, "", List.of(), true);
    }
}
