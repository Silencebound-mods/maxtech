package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.Specimen;

/**
 * One specimen's cycle as the lab rolls it and the gel vat's screen shows it: the cycle time, the kills, the nutrient
 * and MU a cycle costs and the chance it succeeds, from the specimen's danger class, generation and values, the vat's
 * upgrades, whether the cycle is boosted and the server config. The lab's rolls and the screen read the same numbers
 * here, so the screen never shows a cost the lab does not take. Pure over the config; any thread.
 * <p>
 * Cycle time: the class's base ({@code rolls.cycleTicksI} to {@code V}), divided by Boost
 * ({@code rates.boostSpeedPercent}) and by the speed upgrade ({@code upgrades.speedPercentTier<n>}), times the Growth
 * percent (Farms PRD 7.1, {@code traits.growthPercentAt10}), each step rounded down, at least 1 tick. Cost: the base
 * per kill ({@code rolls.nutrientPerRoll}, {@code rolls.muPerRoll}) times the kills (the batch upgrade,
 * {@code upgrades.batchKillsTier<n>}; PRD 9: twice the loot costs twice), times the class percent, then for nutrient
 * the Boost percent ({@code rates.boostNutrientPercent}), then the Strength percent
 * ({@code traits.strengthPercentAt10}), each step rounded down. MU is the same boosted or not.
 */
public final class CycleNumbers {
    /** Highest tier of the gel vat's speed upgrade. */
    public static final int SPEED_TIERS = 5;
    /** Highest tier of the gel vat's batch upgrade. */
    public static final int BATCH_TIERS = 4;

    private CycleNumbers() {
    }

    /**
     * Ticks one cycle of a {@code danger} specimen with {@code growth} takes, boosted or not, with speed upgrade
     * {@code speedTier} (0 for none); at least 1.
     */
    public static int cycleTicks(DangerClass danger, boolean boosted, int speedTier, int growth) {
        return cycleTicks(FarmsServerConfig.rollsCycleTicks(danger),
                boosted ? FarmsServerConfig.ratesBoostSpeedPercent() : 100, speedPercent(speedTier),
                traitPercent(growth, FarmsServerConfig.traitsGrowthPercentAt10()));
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
     * not, with batch upgrade {@code batchTier} (0 for none).
     */
    public static long nutrientPerCycle(DangerClass danger, boolean boosted, int batchTier, int strength) {
        return cost(FarmsServerConfig.rollsNutrientPerRoll(), kills(batchTier),
                FarmsServerConfig.rollsCostPercent(danger),
                boosted ? FarmsServerConfig.ratesBoostNutrientPercent() : 100,
                traitPercent(strength, FarmsServerConfig.traitsStrengthPercentAt10()));
    }

    /**
     * MU one cycle of a {@code danger} specimen with {@code strength} takes, failed cycles too, with batch upgrade
     * {@code batchTier} (0 for none); the same boosted or not.
     */
    public static long muPerCycle(DangerClass danger, int batchTier, int strength) {
        return cost(FarmsServerConfig.rollsMuPerRoll(), kills(batchTier), FarmsServerConfig.rollsCostPercent(danger),
                100, traitPercent(strength, FarmsServerConfig.traitsStrengthPercentAt10()));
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

    /** The hub tank's fill in whole percent, rounded down; 0 for no capacity. */
    public static int fillPercent(long amount, long capacity) {
        return capacity <= 0 ? 0 : (int) Math.clamp(amount * 100 / capacity, 0, 100);
    }
}
