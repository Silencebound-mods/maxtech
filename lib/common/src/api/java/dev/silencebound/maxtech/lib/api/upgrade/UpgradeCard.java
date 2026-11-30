package dev.silencebound.maxtech.lib.api.upgrade;

import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import org.jetbrains.annotations.ApiStatus;

/**
 * An item that is an upgrade card: one {@link UpgradeKind} at one tier. Implement it on the card's {@code Item} class;
 * {@link UpgradeSlots} finds cards by it. Any thread; the value comes from the kind's function.
 */
@ApiStatus.Experimental
public interface UpgradeCard {
    /** The kind of upgrade the card is. */
    UpgradeKind upgradeKind();

    /** The card's tier, 1 to the kind's {@link UpgradeKind#maxTier()}. */
    int upgradeTier();

    /** One card's value at the current config. */
    default long upgradeValue() {
        return upgradeKind().value(upgradeTier());
    }

    /** Adds the card's line ({@link UpgradeKind#describe} of its value) to {@code tooltip}. */
    default void appendUpgradeTooltip(TooltipBuilder tooltip) {
        tooltip.line(upgradeKind().describe(upgradeValue()));
    }
}
