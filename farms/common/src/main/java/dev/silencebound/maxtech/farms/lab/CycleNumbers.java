package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.DangerClass;

/**
 * One specimen's cycle as the lab rolls it and the gel vat's screen shows it: the cycle time, the nutrient and MU a
 * cycle costs and the chance it succeeds, from the specimen's danger class and generation and the server config. The
 * lab's rolls and the screen read the same numbers here, so the screen never shows a cost the lab does not take. Pure
 * over the config; any thread.
 */
public final class CycleNumbers {
    private CycleNumbers() {
    }

    /** Ticks one cycle of a {@code danger} specimen takes ({@code rolls.cycleTicksI} to {@code V}). */
    public static int cycleTicks(DangerClass danger) {
        return FarmsServerConfig.rollsCycleTicks(danger);
    }

    /** Nutrient in mB one cycle of a {@code danger} specimen takes, failed cycles too. */
    public static long nutrientPerCycle(DangerClass danger) {
        return RollCost.forSpecimen(FarmsServerConfig.rollsNutrientPerRoll(), LabRolls.KILLS_PER_SPECIMEN,
                FarmsServerConfig.rollsCostPercent(danger));
    }

    /** MU one cycle of a {@code danger} specimen takes, failed cycles too. */
    public static long muPerCycle(DangerClass danger) {
        return RollCost.forSpecimen(FarmsServerConfig.rollsMuPerRoll(), LabRolls.KILLS_PER_SPECIMEN,
                FarmsServerConfig.rollsCostPercent(danger));
    }

    /** The chance in basis points ({@link SuccessCurve#CERTAIN} is certain) that a cycle succeeds. */
    public static int chance(int generation, DangerClass danger) {
        return FarmsServerConfig.successCurve().chance(generation, danger, FarmsServerConfig.successStart(danger),
                FarmsServerConfig.successMaxPercent());
    }
}
