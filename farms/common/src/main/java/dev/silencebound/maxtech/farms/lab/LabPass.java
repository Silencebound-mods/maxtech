package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.farms.booster.CatalystItem;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.farms.research.CultureCredit;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.jspecify.annotations.Nullable;

/**
 * What a lab's batched pass ({@link LabRolls}) hands its specimens ({@link LabSpecimen}): the config it read once for
 * the pass, the hub's medium, the seeded random and where drops go. One per lab, reused every pass, so a pass allocates
 * nothing for it. Server thread only.
 */
public final class LabPass {
    final ServerLevel level;
    final RandomSource random = new XoroshiroRandomSource(0);
    /** The pass's drops, before they are merged into stacks. */
    final ObjectArrayList<ItemStack> loot = new ObjectArrayList<>();
    final Consumer<ItemStack> collect = loot::add;
    /** The research points and counters the pass's successful cycles earn their owners. */
    final CultureCredit credit = new CultureCredit();
    /** The server limits, read once per pass. */
    int floorTicks;
    long baseYield = CycleNumbers.CERTAIN_YIELD;
    boolean xpDrops;
    boolean playerKillDrops = true;
    /** The roll prices, read once per pass. */
    long nutrientPerKill;
    long muPerKill;
    int boostNutrient;
    int strengthAtTen;
    /** The trait config, read once per pass. */
    int gainAtTen;
    double luckyMultiplier = 1.0;
    int frugalEvery;
    int hardySpeed = 100;
    /**
     * The catalyst chances in percent by tier (index 1 to 3) and how many cycles a catalyst lasts, read once per pass.
     */
    final int[] catalystPercent = new int[4];
    int catalystCycles = 1;
    /** The nutrient in the hub's tank and its tier as the pass found them; null without a medium. */
    long nutrientLeft;
    @Nullable
    MediumTier hubMedium;
    /** The hub's medium tier and the highest danger class it allows; null without a medium. */
    @Nullable
    MediumTier medium;
    @Nullable
    DangerClass maxClass;
    /** The success and drop config, read once a pass has paid. */
    @Nullable
    SuccessCurve curve;
    int maxPercent;
    VirtualKills.Mode virtualKills = VirtualKills.Mode.OFF;
    /** The last {@link #quote}. */
    long quotedNutrient;
    long quotedMu;
    /** Experience the pass's kills give. */
    long xp;
    /** Items the specimens' drop filters discarded, over every pass. */
    long discarded;

    LabPass(ServerLevel level) {
        this.level = level;
    }

    /** What the pass's successful cycles earn their owners' teams. */
    public CultureCredit credit() {
        return credit;
    }

    /** The lab's level. */
    public ServerLevel level() {
        return level;
    }

    /** The shortest cycle the server allows, in ticks; 0 for no floor. */
    public int floorTicks() {
        return floorTicks;
    }

    /** The price of one cycle of the specimen being quoted: {@code nutrient} mB of medium and {@code mu} MU. */
    public void quote(long nutrient, long mu) {
        quotedNutrient = nutrient;
        quotedMu = mu;
    }

    /** Adds a drop of a successful cycle; the pass merges the drops into stacks and puts them into the hub. */
    public void drop(ItemStack stack) {
        loot.add(stack);
    }

    /** The hub's medium tier, or null without a medium; set while the pass quotes and rolls. */
    public @Nullable MediumTier medium() {
        return medium;
    }

    /** The pass's seeded random, for the rolls of its successful cycles. */
    public RandomSource random() {
        return random;
    }

    /** The server's yield in basis points ({@link CycleNumbers#yieldBasisPoints}), read once per pass. */
    public long baseYield() {
        return baseYield;
    }

    /** Nutrient of a boosted cycle in percent of a normal one ({@code rates.boostNutrientPercent}). */
    public int boostNutrientPercent() {
        return boostNutrient;
    }

    /** Nutrient and MU at Strength 10 in percent ({@code traits.strengthPercentAt10}). */
    public int strengthPercentAt10() {
        return strengthAtTen;
    }

    /**
     * The chance in {@link SuccessCurve#CERTAIN} parts that a paid cycle of a specimen at {@code stability} succeeds on
     * the class I curve, for kinds without danger classes; -1 before the pass has paid.
     */
    public int chanceAt(int stability) {
        SuccessCurve current = curve;
        return current == null ? -1 : current.chance(stability, DangerClass.I, 0, maxPercent);
    }

    /**
     * The rolls of a successful cycle of a specimen with {@code gain}, with Gain's bonus rolls added: each of
     * {@code rolls} rolls once more at the Gain chance ({@code traits.gainPercentAt10}).
     */
    public int gainRolls(int rolls, int gain) {
        return CycleNumbers.gainRolls(rolls, CycleNumbers.gainChance(gain, gainAtTen), random);
    }

    /**
     * The chance in percent of the catalyst in {@code slots}' {@code slot} ({@link Boosters}) for a block of
     * {@code owner}'s team: 0 without one, and 0 for a catalyst II or III the team has not researched, so it opens
     * nothing and takes no wear (FM7 item 7).
     */
    public int catalystPercent(OwnerRecord owner, ItemSlots slots, int slot) {
        int tier = CatalystItem.tierOf(slots.stack(slot));
        FarmsGate gate = FarmsGates.ofCatalyst(tier);
        if (gate != null && !gate.test(level, owner)) {
            return 0;
        }
        return catalystPercent[tier];
    }

    /** {@code climate} for a block of {@code owner}'s team; null (no card) while climate cards are not researched. */
    public @Nullable TagKey<Biome> climate(OwnerRecord owner, @Nullable TagKey<Biome> climate) {
        return climate != null && !FarmsGates.CLIMATE_CARD.test(level, owner) ? null : climate;
    }

    /** Counts one successful cycle on the catalyst in {@code slots}' {@code slot}, which is gone at its last. */
    public void wearCatalyst(ItemSlots slots, int slot) {
        Boosters.wear(slots, slot, catalystCycles);
    }

    /** What a specimen with {@code traits} (a {@link SpecimenTrait} mask) multiplies its rare drop chances by. */
    public double lucky(int traits) {
        return (traits & SpecimenTrait.LUCKY.bit()) != 0 ? luckyMultiplier : 1.0;
    }

    /** Sets the medium the specimens see; the hub's, or the one a Hardy specimen ran on last while it runs dry. */
    void useMedium(@Nullable MediumTier tier) {
        medium = tier;
        maxClass = ClassGate.maxClass(tier);
    }

    /** Counts {@code count} items a specimen's drop filter discarded. */
    public void discarded(long count) {
        discarded += count;
    }

    /** Clears what one pass left; the counters over every pass stay. */
    void endPass() {
        loot.clear();
        credit.endPass();
        xp = 0;
    }
}
