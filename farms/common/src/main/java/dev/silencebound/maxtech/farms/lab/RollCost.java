package dev.silencebound.maxtech.farms.lab;

/**
 * What a lab's rolls cost (Farms PRD 9: cost scales with output). One roll of one specimen costs the configured
 * nutrient and MU per kill it rolls; in FM1 every specimen rolls one kill per cycle (batch upgrades multiply it later),
 * so twice the kills cost twice the nutrient and MU. A roll costs the same whatever the loot table gives. A lab short
 * of nutrient or MU rolls as many of its specimens as it can pay (brownout slows the lab instead of stopping it). Pure;
 * sums saturate at {@link Long#MAX_VALUE}.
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
     * How many of {@code wanted} specimens, each rolling {@code killsEach} kills, the lab can pay from {@code nutrient}
     * mB and {@code mu} MU; 0 to {@code wanted}.
     */
    static int affordable(int wanted, int killsEach, long nutrientPerKill, long nutrient, long muPerKill, long mu) {
        if (wanted <= 0) {
            return 0;
        }
        long each = Math.max(1, killsEach);
        long byNutrient = paid(scaled(nutrientPerKill, each), nutrient);
        long byMu = paid(scaled(muPerKill, each), mu);
        return (int) Math.min(wanted, Math.min(byNutrient, byMu));
    }

    /** How many specimens at {@code each} fit in {@code available}; unbounded for a free roll. */
    private static long paid(long each, long available) {
        if (each <= 0) {
            return Long.MAX_VALUE;
        }
        return Math.max(0, available) / each;
    }
}
