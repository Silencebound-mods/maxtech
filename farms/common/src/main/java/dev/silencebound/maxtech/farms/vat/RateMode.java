package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.lib.api.menu.MenuChoice;
import java.util.Locale;

/**
 * A gel vat's rate (Farms PRD 8), set per vat: Normal is the standard rate; Boost runs faster for more nutrient per
 * cycle ({@code rates.boostSpeedPercent}, {@code rates.boostNutrientPercent}); Auto boosts while the hub's tank is
 * above {@code rates.autoBoostAbovePercent} and runs at the normal rate below {@code rates.autoNormalBelowPercent},
 * keeping its last rate in between, so it never empties the tank on boost. Immutable; any thread.
 */
public enum RateMode implements MenuChoice {
    NORMAL, BOOST, AUTO;

    private final String key = "gui.maxtech_farms.gel_vat.rate." + name().toLowerCase(Locale.ROOT);

    @Override
    public String translationKey() {
        return key;
    }

    /**
     * Whether a vat in this mode boosts its next cycle: Boost always, Normal never, Auto by the tank's fill in percent
     * ({@code fillPercent}) against the two thresholds, keeping {@code boosting} (its last rate) between them.
     */
    public boolean boosts(boolean boosting, int fillPercent, int boostAbove, int normalBelow) {
        return switch (this) {
            case NORMAL -> false;
            case BOOST -> true;
            case AUTO -> fillPercent > boostAbove || (boosting && fillPercent >= normalBelow);
        };
    }
}
