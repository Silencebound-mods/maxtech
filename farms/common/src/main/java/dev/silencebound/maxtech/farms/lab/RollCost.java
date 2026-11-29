package dev.silencebound.maxtech.farms.lab;

/**
 * What a lab's rolls cost (Farms PRD 9: cost scales with output and danger class). One cycle of one specimen costs the
 * configured nutrient and MU per kill it rolls, times its class's cost percent ({@code rolls.costPercentI} to
 * {@code V}); in FM2 every specimen rolls one kill per cycle (batch upgrades multiply it later), so twice the kills
 * cost twice the nutrient and MU. A cycle costs the same whether it succeeds or not and whatever the loot table gives.
 * A lab short of nutrient or MU rolls the specimens it can pay, in order (brownout slows the lab instead of stopping
 * it). Pure; results saturate at {@link Long#MAX_VALUE}.
 */
final class RollCost {
    private RollCost() {
    }

    /** The cost of {@code kills} kills at {@code perKill} each; 0 for no kills or a free roll. */
    static long scaled(long perKill, long kills) {
        if (perKill <= 0 || kills <= 0) {
            return 0;
        }
        return kills > Long.MAX_VALUE / perKill ? Long.MAX_VALUE : perKill * kills;
    }

    /**
     * One specimen's cost per cycle: {@code kills} kills at {@code perKill} each, times {@code classPercent} / 100,
     * rounded down; 0 for a free roll or a class percent of 0 or less.
     */
    static long forSpecimen(long perKill, long kills, int classPercent) {
        long base = scaled(perKill, kills);
        if (base == 0 || classPercent <= 0) {
            return 0;
        }
        if (base > Long.MAX_VALUE / classPercent) {
            return base / 100 > Long.MAX_VALUE / classPercent ? Long.MAX_VALUE : base / 100 * classPercent;
        }
        return base * classPercent / 100;
    }

    /** Whether {@code cost} more fits in {@code available} after {@code spent}; a free cost always fits. */
    static boolean fits(long spent, long cost, long available) {
        return cost <= 0 || (cost <= available && spent <= available - cost);
    }
}
