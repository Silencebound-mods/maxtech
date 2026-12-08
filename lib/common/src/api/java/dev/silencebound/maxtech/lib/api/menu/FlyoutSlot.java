package dev.silencebound.maxtech.lib.api.menu;

/**
 * A menu slot that sits in a side tab's flyout rather than on the panel, such as an {@link UpgradeSlot}: the tab column
 * lets clicks through to it inside the open flyout and keeps it hoverable there. A marker for slot classes; the slot's
 * {@code isActive} says whether the flyout shows it now. Used on the thread of its menu.
 */
public interface FlyoutSlot {
}
