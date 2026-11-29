package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.DangerClass;

/**
 * One specimen's cycle as the lab rolls it and the gel vat's screen shows it: the cycle time, the nutrient and MU a
 * cycle costs and the chance it succeeds, from the specimen's danger class and generation, whether the cycle is boosted
 * (Farms PRD 8: faster for more nutrient, {@code rates.boostSpeedPercent} and {@code rates.boostNutrientPercent}; MU
 * per cycle is unchanged) and the server config. The lab's rolls and the screen read the same numbers here, so the
 * screen never shows a cost the lab does not take. Pure over the config; any thread.
 */
public final class CycleNumbers {
    private CycleNumbers() {
    }

    /** Ticks one cycle of a {@code danger} specimen takes ({@code rolls.cycleTicksI} to {@code V}), at least 1. */
    public static int cycleTicks(DangerClass danger, boolean boosted) {
        int ticks = FarmsServerConfig.rollsCycleTicks(danger);
        return boosted ? boosted(ticks, FarmsServerConfig.ratesBoostSpeedPercent()) : ticks;
    }

    /** {@code ticks} at {@code speedPercent} of the normal rate, rounded down, at least 1. */
    static int boosted(int ticks, int speedPercent) {
        return speedPercent <= 100 ? ticks : (int) Math.max(1, (long) ticks * 100 / speedPercent);
    }

    /** Nutrient in mB one cycle of a {@code danger} specimen takes, failed cycles too. */
    public static long nutrientPerCycle(DangerClass danger, boolean boosted) {
        long nutrient = RollCost.forSpecimen(FarmsServerConfig.rollsNutrientPerRoll(), LabRolls.KILLS_PER_SPECIMEN,
                FarmsServerConfig.rollsCostPercent(danger));
        return boosted ? RollCost.forSpecimen(nutrient, 1, FarmsServerConfig.ratesBoostNutrientPercent()) : nutrient;
    }

    /** MU one cycle of a {@code danger} specimen takes, failed cycles too; the same boosted or not. */
    public static long muPerCycle(DangerClass danger) {
        return RollCost.forSpecimen(FarmsServerConfig.rollsMuPerRoll(), LabRolls.KILLS_PER_SPECIMEN,
                FarmsServerConfig.rollsCostPercent(danger));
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
