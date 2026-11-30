package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import net.minecraft.util.RandomSource;

/**
 * One specimen's cycle as the lab rolls it and the gel vat's screen shows it: the cycle time, the kills, the nutrient
 * and MU a cycle costs and the chance it succeeds, from the specimen's danger class, generation and values, the vat's
 * upgrades, whether the cycle is boosted and the server config. The lab's rolls and the screen read the same numbers
 * here, so the screen never shows a cost the lab does not take. Pure over the config; any thread.
 * <p>
 * Cycle time: the class's base ({@code rolls.cycleTicksI} to {@code V}), divided by Boost
 * ({@code rates.boostSpeedPercent}) and by the speed upgrades ({@code upgrades.speedPercentTier<n>}), times the Growth
 * percent (Farms PRD 7.1, {@code traits.growthPercentAt10}), each step rounded down, at least 1 tick. Cost: the base
 * per kill ({@code rolls.nutrientPerRoll}, {@code rolls.muPerRoll}) times the kills (the batch upgrades,
 * {@code upgrades.batchKillsTier<n>}; PRD 9: twice the loot costs twice), times the class percent, then for nutrient
 * the Boost percent ({@code rates.boostNutrientPercent}), then the Strength percent
 * ({@code traits.strengthPercentAt10}), each step rounded down. MU is the same boosted or not.
 * <p>
 * Upgrades of one kind stack (owner 2026-11-30): each speed upgrade adds its percent above 100 and the batch upgrades'
 * kills add up, so two speed II at 250 % run at 400 % and two batch x4 roll 8 kills; none is 100 % and 1 kill. The vat
 * sums them when its slots change ({@link #stackedSpeedPercent}, {@link #stackedKills}).
 * <p>
 * Server limits (Farms PRD 9, all off by default): a floor on the cycle time ({@code limits.minCycleSeconds}), and a
 * yield in basis points that scales a successful cycle's kills ({@link #yieldBasisPoints}, {@link #scaledKills}) from
 * the global multiplier ({@code limits.yieldMultiplier}) and the diminishing returns of several vats of a lab on one
 * mob ({@code limits.diminishingPercent}). The cost of a cycle does not change with them.
 */
public final class CycleNumbers {
    /** Highest tier of the gel vat's speed upgrade. */
    public static final int SPEED_TIERS = 5;
    /** Highest tier of the gel vat's batch upgrade. */
    public static final int BATCH_TIERS = 4;
    /** Most kills one cycle rolls, however many batch upgrades stack; also the highest kills one tier may set. */
    public static final int MAX_KILLS = 1024;
    /** Highest player-kill chance in percent per kill, however many player-kill upgrades stack (owner, 2026-11-30). */
    public static final int PLAYER_KILL_CAP = 10;

    private CycleNumbers() {
    }

    /**
     * Ticks one cycle of a {@code danger} specimen with {@code growth} takes, boosted or not, with the vat's speed
     * upgrades at {@code speedPercent} (100 for none); at least 1 and at least the server's floor
     * ({@code limits.minCycleSeconds}).
     */
    public static int cycleTicks(DangerClass danger, boolean boosted, int speedPercent, int growth) {
        return cycleTicks(danger, boosted, speedPercent, growth, FarmsServerConfig.limitsMinCycleTicks());
    }

    /**
     * {@link #cycleTicks(DangerClass, boolean, int, int)} with the floor in ticks given, for the lab's pass, which
     * reads it once (0 for none).
     */
    public static int cycleTicks(DangerClass danger, boolean boosted, int speedPercent, int growth, int floorTicks) {
        return Math.max(floorTicks,
                cycleTicks(FarmsServerConfig.rollsCycleTicks(danger),
                        boosted ? FarmsServerConfig.ratesBoostSpeedPercent() : 100, speedPercent,
                        traitPercent(growth, FarmsServerConfig.traitsGrowthPercentAt10())));
    }

    /**
     * {@code base} ticks at {@code boostPercent} and {@code speedPercent} of the normal rate, times
     * {@code growthPercent} / 100, each step rounded down, at least 1.
     */
    static int cycleTicks(int base, int boostPercent, int speedPercent, int growthPercent) {
        long ticks = base;
        if (boostPercent > 100) {
            ticks = ticks * 100 / boostPercent;
        }
        if (speedPercent > 100) {
            ticks = ticks * 100 / speedPercent;
        }
        if (growthPercent < 100) {
            ticks = ticks * Math.max(0, growthPercent) / 100;
        }
        return (int) Math.clamp(ticks, 1, Integer.MAX_VALUE);
    }

    /** Cycle speed of speed upgrade {@code tier} in percent; 100 for none (tier 0). */
    public static int speedPercent(int tier) {
        return tier <= 0 ? 100 : FarmsServerConfig.upgradesSpeedPercent(Math.min(tier, SPEED_TIERS));
    }

    /** Kills per cycle with batch upgrade {@code tier}; 1 for none (tier 0). */
    public static int kills(int tier) {
        return tier <= 0 ? 1 : FarmsServerConfig.upgradesBatchKills(Math.min(tier, BATCH_TIERS));
    }

    /** The config's speed percent of each tier, by tier - 1, into {@code into} ({@link #SPEED_TIERS} long). */
    public static void speedTable(int[] into) {
        for (int tier = 1; tier <= SPEED_TIERS; tier++) {
            into[tier - 1] = speedPercent(tier);
        }
    }

    /** The config's kills of each tier, by tier - 1, into {@code into} ({@link #BATCH_TIERS} long). */
    public static void killsTable(int[] into) {
        for (int tier = 1; tier <= BATCH_TIERS; tier++) {
            into[tier - 1] = kills(tier);
        }
    }

    /**
     * Cycle speed in percent of the speed upgrades in a vat's slots: {@code tiers} holds each slot's speed tier (0 for
     * an empty slot or another upgrade), {@code percents} each tier's percent by tier - 1. 100 plus each upgrade's
     * bonus above 100.
     */
    public static int stackedSpeedPercent(int[] tiers, int[] percents) {
        long percent = 100;
        for (int tier : tiers) {
            if (tier > 0) {
                percent += Math.max(0, percents[Math.min(tier, percents.length) - 1] - 100);
            }
        }
        return (int) Math.min(percent, Integer.MAX_VALUE);
    }

    /**
     * Player-kill chance in percent per kill of {@code cards} player-kill upgrades of {@code percentEach} each: the
     * cards add up, at most {@link #PLAYER_KILL_CAP}; 0 for none.
     */
    public static int stackedPlayerKillPercent(int cards, int percentEach) {
        return (int) Math.clamp((long) cards * percentEach, 0, PLAYER_KILL_CAP);
    }

    /**
     * Kills per cycle of the batch upgrades in a vat's slots: {@code tiers} holds each slot's batch tier (0 for an
     * empty slot or another upgrade), {@code kills} each tier's kills by tier - 1. The upgrades' kills added up, 1 for
     * none, at most {@link #MAX_KILLS}.
     */
    public static int stackedKills(int[] tiers, int[] kills) {
        long total = 0;
        for (int tier : tiers) {
            if (tier > 0) {
                total += Math.max(1, kills[Math.min(tier, kills.length) - 1]);
            }
        }
        return (int) Math.clamp(total, 1, MAX_KILLS);
    }

    /**
     * A specimen value's effect in percent, linear from 100 at {@link Specimen#MIN_VALUE} to {@code atTen} at
     * {@link Specimen#MAX_VALUE}, rounded down; values outside are clamped.
     */
    public static int traitPercent(int value, int atTen) {
        int steps = Math.clamp(value, Specimen.MIN_VALUE, Specimen.MAX_VALUE) - Specimen.MIN_VALUE;
        int span = Specimen.MAX_VALUE - Specimen.MIN_VALUE;
        return 100 - Math.floorDiv((100 - atTen) * steps, span);
    }

    /**
     * Nutrient in mB one cycle of a {@code danger} specimen with {@code strength} takes, failed cycles too, boosted or
     * not, for {@code kills} kills (the vat's batch upgrades; 1 for none).
     */
    public static long nutrientPerCycle(DangerClass danger, boolean boosted, int kills, int strength) {
        return cost(FarmsServerConfig.rollsNutrientPerRoll(), kills, FarmsServerConfig.rollsCostPercent(danger),
                boosted ? FarmsServerConfig.ratesBoostNutrientPercent() : 100,
                traitPercent(strength, FarmsServerConfig.traitsStrengthPercentAt10()));
    }

    /**
     * MU one cycle of a {@code danger} specimen with {@code strength} takes, failed cycles too, for {@code kills} kills
     * (the vat's batch upgrades; 1 for none); the same boosted or not.
     */
    public static long muPerCycle(DangerClass danger, int kills, int strength) {
        return cost(FarmsServerConfig.rollsMuPerRoll(), kills, FarmsServerConfig.rollsCostPercent(danger), 100,
                traitPercent(strength, FarmsServerConfig.traitsStrengthPercentAt10()));
    }

    /**
     * {@code kills} at {@code perKill} each, times {@code classPercent}, {@code ratePercent} and
     * {@code strengthPercent} / 100 in turn, each step rounded down; saturates at {@link Long#MAX_VALUE}.
     */
    static long cost(long perKill, int kills, int classPercent, int ratePercent, int strengthPercent) {
        long cost = RollCost.forSpecimen(perKill, kills, classPercent);
        if (ratePercent != 100) {
            cost = RollCost.forSpecimen(cost, 1, ratePercent);
        }
        if (strengthPercent != 100) {
            cost = RollCost.forSpecimen(cost, 1, strengthPercent);
        }
        return cost;
    }

    /** The chance in basis points ({@link SuccessCurve#CERTAIN} is certain) that a cycle succeeds. */
    public static int chance(int generation, DangerClass danger) {
        return FarmsServerConfig.successCurve().chance(generation, danger, FarmsServerConfig.successStart(danger),
                FarmsServerConfig.successMaxPercent());
    }

    /** The yield in basis points that keeps the kills as they are. */
    public static final int CERTAIN_YIELD = 10_000;

    /**
     * A vat's yield in basis points of its kills: {@code multiplier} times {@code diminishingPercent} / 100 to the
     * power of {@code rank}, the number of vats of the lab on the same mob before it. 10 000 with the limits off (1.0,
     * 100).
     */
    public static long yieldBasisPoints(double multiplier, int diminishingPercent, int rank) {
        double factor = multiplier;
        if (diminishingPercent < 100 && rank > 0) {
            factor *= Math.pow(diminishingPercent / 100.0, rank);
        }
        return Math.max(0L, Math.round(factor * CERTAIN_YIELD));
    }

    /**
     * {@code kills} scaled by {@code yieldBasisPoints}: the whole kills, plus one more at the chance of the fraction.
     * {@code random} is drawn from only when there is a fraction, so the limits off draw nothing. At most
     * {@link Integer#MAX_VALUE}.
     */
    public static int scaledKills(int kills, long yieldBasisPoints, RandomSource random) {
        if (yieldBasisPoints == CERTAIN_YIELD) {
            return kills;
        }
        long scaled = kills * yieldBasisPoints;
        long whole = scaled / CERTAIN_YIELD;
        long fraction = scaled % CERTAIN_YIELD;
        if (fraction > 0 && random.nextInt(CERTAIN_YIELD) < fraction) {
            whole++;
        }
        return (int) Math.min(whole, Integer.MAX_VALUE);
    }

    /** The hub tank's fill in whole percent, rounded down; 0 for no capacity. */
    public static int fillPercent(long amount, long capacity) {
        return capacity <= 0 ? 0 : (int) Math.clamp(amount * 100 / capacity, 0, 100);
    }
}
