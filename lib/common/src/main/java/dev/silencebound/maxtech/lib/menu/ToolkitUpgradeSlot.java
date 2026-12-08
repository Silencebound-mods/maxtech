package dev.silencebound.maxtech.lib.menu;

import dev.silencebound.maxtech.lib.api.menu.FlyoutSlot;
import dev.silencebound.maxtech.lib.inventory.LibItemSlots;
import java.util.function.BooleanSupplier;

/**
 * A toolkit slot in a menu definition's upgrades tab: like any {@link ToolkitSlot} it follows its slot's role, but it
 * sits in the tab's flyout and is active (drawn, hovered, clickable) only while {@code shown} says the flyout shows it.
 * The server never asks, so shift-clicks move cards in and out with the flyout closed. One menu's thread.
 */
public final class ToolkitUpgradeSlot extends ToolkitSlot implements FlyoutSlot {
    private final BooleanSupplier shown;

    ToolkitUpgradeSlot(LibItemSlots slots, int index, int x, int y, BooleanSupplier shown) {
        super(slots, index, x, y);
        this.shown = shown;
    }

    @Override
    public boolean isActive() {
        return shown.getAsBoolean();
    }
}
