package dev.silencebound.maxtech.farms.vat;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.Util;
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
 */
public final class GelVatBlockEntity extends BlockEntity {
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
     * one gel vat upgrade each ({@link VatUpgradeItem}).
     */
    public static final ItemSlots.Builder SHAPE = ItemSlots.builder(SIZE)
            .input(SPECIMEN, SPECIMEN + 1, GelVatBlockEntity::accepts).limit(SPECIMEN, SPECIMEN + 1, 1)
            .input(UPGRADE_FIRST, SIZE, stack -> stack.getItem() instanceof VatUpgradeItem)
            .limit(UPGRADE_FIRST, SIZE, 1);
    /** A new vat's filter: an empty deny list, which passes every drop. */
    public static final SlotFilter<ItemKey> NO_FILTER = SlotFilter.items(FILTER_SLOTS, FILTER_TAGS);

    private static final Codec<SlotFilter<ItemKey>> FILTER_CODEC = SlotFilter.codec(ResourceKinds.ITEM, FILTER_SLOTS,
            FILTER_TAGS);
    private static final String ITEMS = "items";
    private static final String FILTER = "filter";
    /** FM1's save of the specimen, before the vat had slots; read once and saved as a slot. */
    private static final String LEGACY_SPECIMEN = "specimen";
    private static final String NEXT_ROLL = "next_roll";
    private static final String RATE_MODE = "rate_mode";
    private static final String BOOSTING = "boosting";
    private static final String OWNER = "owner";
    private static final String PLACED_AT = "placed_at";

    private final ItemSlots slots = SHAPE.build(this::slotChanged);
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
    /** The player who placed the vat; the nil UUID when no player did. */
    private UUID owner = Util.NIL_UUID;
    /** Game time the vat was first loaded, saved, so the owner's vats keep their order; -1 until then. */
    private long placedAt = -1;
    /** Vats of the owner on the same mob placed before this one ({@link SameMobVats}). */
    private int sameMobRank;
    /** The group of {@link SameMobVats} the vat is in, or null. */
    private SameMobVats.@Nullable Key indexed;
    /**
     * Whether {@link #speedPercent}, {@link #kills}, {@link #growth} and {@link #strength} were read from the slots
     * since they last changed, at config {@link #numbersGeneration}; the lab reads them every pass, so they are kept
     * rather than summed again.
     */
    private boolean numbersKnown;
    private int numbersGeneration;
    private int speedPercent = 100;
    private int kills = 1;
    private int playerKillPercent;
    /** Each upgrade slot's speed and batch tier (0 for none) and the config's tier tables, while the sums are read. */
    private final int[] speedTiers = new int[UPGRADES];
    private final int[] batchTiers = new int[UPGRADES];
    private final int[] speedTable = new int[CycleNumbers.SPEED_TIERS];
    private final int[] killsTable = new int[CycleNumbers.BATCH_TIERS];
    private int growth = Specimen.MIN_VALUE;
    private int strength = Specimen.MIN_VALUE;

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
        reindex();
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
    }

    /** The player who placed the vat; the nil UUID when no player did. */
    public UUID owner() {
        return owner;
    }

    /** Sets the vat's owner; the block sets the placing player. */
    public void setOwner(UUID value) {
        if (!value.equals(owner)) {
            owner = value;
            setChanged();
            reindex();
        }
    }

    /** Game time the vat was first loaded; -1 before. Orders the owner's vats and a lab's vats. */
    public long placedAt() {
        return placedAt;
    }

    /**
     * How many of the owner's loaded vats on the same mob, across all labs, were placed before this one; 0 for the
     * first and for an empty vat. Server thread.
     */
    public int sameMobRank() {
        return sameMobRank;
    }

    void setSameMobRank(int rank) {
        sameMobRank = rank;
    }

    /** Moves the vat into the {@link SameMobVats} group of its owner and mob, or out of all for an empty vat. */
    private void reindex() {
        SameMobVats.Key old = indexed;
        if (old != null) {
            SameMobVats.remove(this, old);
            indexed = null;
            sameMobRank = 0;
        }
        if (level instanceof ServerLevel server && !isRemoved() && placedAt >= 0) {
            EntityType<?> type = mobType(specimen()).orElse(null);
            if (type != null) {
                SameMobVats.Key key = new SameMobVats.Key(owner, type);
                indexed = key;
                SameMobVats.add(server.getServer(), this, key);
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            if (placedAt < 0) {
                placedAt = server.getGameTime();
                setChanged();
            }
            reindex();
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

    /**
     * Cycle speed in percent of the speed upgrades in the vat's slots, stacked by bonus
     * ({@link CycleNumbers#stackedSpeedPercent}); 100 for none.
     */
    public int speedPercent() {
        readNumbers();
        return speedPercent;
    }

    /**
     * Kills per cycle of the batch upgrades in the vat's slots, stacked ({@link CycleNumbers#stackedKills}); 1 for
     * none.
     */
    public int kills() {
        readNumbers();
        return kills;
    }

    /**
     * Chance in percent per kill of each player-kill drop, from the player-kill upgrades in the vat's slots
     * ({@link CycleNumbers#stackedPlayerKillPercent}); 0 for none.
     */
    public int playerKillPercent() {
        readNumbers();
        return playerKillPercent;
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

    /** Sums the upgrades and reads the specimen's values from the slots, once after each slot or config change. */
    private void readNumbers() {
        int generation = FarmsServerConfig.generation();
        if (numbersKnown && numbersGeneration == generation) {
            return;
        }
        numbersKnown = true;
        numbersGeneration = generation;
        int playerKillCards = 0;
        for (int i = 0; i < UPGRADES; i++) {
            speedTiers[i] = 0;
            batchTiers[i] = 0;
            if (slots.stack(UPGRADE_FIRST + i).getItem() instanceof VatUpgradeItem upgrade) {
                switch (upgrade.kind()) {
                    case SPEED -> speedTiers[i] = upgrade.tier();
                    case BATCH -> batchTiers[i] = upgrade.tier();
                    case PLAYER_KILL -> playerKillCards++;
                }
            }
        }
        playerKillPercent = CycleNumbers.stackedPlayerKillPercent(playerKillCards,
                FarmsServerConfig.upgradesPlayerKillPercent());
        CycleNumbers.speedTable(speedTable);
        CycleNumbers.killsTable(killsTable);
        speedPercent = CycleNumbers.stackedSpeedPercent(speedTiers, speedTable);
        kills = CycleNumbers.stackedKills(batchTiers, killsTable);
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
        RateMode locked = FarmsServerConfig.ratesLockedMode().mode();
        return locked != null ? locked : chosenRate;
    }

    /** The rate the player chose, which a locked rate overrides. */
    public RateMode chosenRate() {
        return chosenRate;
    }

    /**
     * Sets the player's rate, from the screen's switch; the lab takes it at its next pass. Ignored while a pack locks
     * the rate (the switch is hidden then).
     */
    public void setRateMode(RateMode mode) {
        if (mode == chosenRate || FarmsServerConfig.ratesLockedMode() != RateLock.OFF) {
            return;
        }
        chosenRate = mode;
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
            // A placed vat is a new vat: its placer owns it from the time it loads.
            data.remove(OWNER);
            data.remove(PLACED_AT);
            stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), data));
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        reindex();
        // The lab finds the vat gone when its tubes look again; its rolls skip a removed vat until then.
        lab = null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), portRegistries, tag);
        super.saveAdditional(tag, portRegistries);
        slots.save(out.child(ITEMS));
        if (!filter.equals(NO_FILTER)) {
            out.store(FILTER, FILTER_CODEC, filter);
        }
        if (nextRoll >= 0) {
            out.putLong(NEXT_ROLL, nextRoll);
        }
        if (boosting) {
            out.putBoolean(BOOSTING, true);
        }
        if (!owner.equals(Util.NIL_UUID)) {
            out.store(OWNER, UUIDUtil.CODEC, owner);
        }
        if (placedAt >= 0) {
            out.putLong(PLACED_AT, placedAt);
        }
        if (chosenRate != RateMode.NORMAL) {
            out.putString(RATE_MODE, chosenRate.name().toLowerCase(Locale.ROOT));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueInput in = TagValueInput.create(PortSaving.reporter(this), portRegistries, tag);
        super.loadAdditional(tag, portRegistries);
        in.child(ITEMS).ifPresent(slots::load);
        if (specimen().isEmpty() && !slots.unknown(SPECIMEN)) {
            in.read(LEGACY_SPECIMEN, ItemStack.CODEC).ifPresent(stack -> slots.set(SPECIMEN, stack));
        }
        filter = in.read(FILTER, FILTER_CODEC).orElse(NO_FILTER);
        nextRoll = Nbt.getLongOr(in, NEXT_ROLL, -1);
        chosenRate = parseRate(Nbt.getStringOr(in, RATE_MODE, ""));
        boosting = Nbt.getBooleanOr(in, BOOSTING, false);
        owner = in.read(OWNER, UUIDUtil.CODEC).orElse(Util.NIL_UUID);
        long savedAt = Nbt.getLongOr(in, PLACED_AT, -1);
        if (savedAt >= 0) {
            placedAt = savedAt;
        }
        rollEntity = null;
        rollEntityKnown = false;
        numbersKnown = false;
        if (indexed != null) {
            // Loaded into a vat already in the level: its owner, mob or place in the order may have changed.
            reindex();
        }
    }
}
