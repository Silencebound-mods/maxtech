package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import org.jspecify.annotations.Nullable;

/**
 * The research gates of one rack kind ({@link RackController}): its tab's Boost and Auto rates, its enriched and
 * advanced specimens, and its upgrade cards. Immutable; any thread.
 *
 * @param boost
 *            the Boost rate
 * @param auto
 *            the Auto rate
 * @param enriched
 *            specimens needing enriched medium
 * @param advanced
 *            specimens needing advanced medium
 * @param cards
 *            the gate of each upgrade card
 */
public record RackGates(FarmsGate boost, FarmsGate auto, FarmsGate enriched, FarmsGate advanced, CardGates cards) {
    /** The gate of an upgrade card of a kind and tier, or null for one that needs no research. */
    @FunctionalInterface
    public interface CardGates {
        /** The gate of a card of {@code kind} at {@code tier}; null for none. */
        @Nullable
        FarmsGate of(VatUpgradeItem.Kind kind, int tier);
    }

    /** The gate of the rate {@code mode}; null for Normal. */
    public @Nullable FarmsGate ofRate(RateMode mode) {
        return switch (mode) {
            case NORMAL -> null;
            case BOOST -> boost;
            case AUTO -> auto;
        };
    }
}
