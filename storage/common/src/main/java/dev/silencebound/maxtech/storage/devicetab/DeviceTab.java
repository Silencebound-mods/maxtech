package dev.silencebound.maxtech.storage.devicetab;

import dev.silencebound.maxtech.storage.MaxtechStorage;

/**
 * The side tabs a device screen can have (B09 item 21b, owner decision 2026-10-18): one column on the panel's right
 * edge, always in this order, showing only the tabs the device has, with no gap for a missing one. Lib's
 * {@link dev.silencebound.maxtech.lib.api.client.gui.tab.TabColumn} applies those rules; this enum holds Storage's set
 * and its order.
 */
public enum DeviceTab {
    /** The device's mode, its redstone mode and its status (logic, load shedding, channels). */
    MODE("mode", 0),
    /** The storage or rule priority. */
    PRIORITY("priority", 1),
    /** Upgrade cards. */
    UPGRADES("upgrades", 2),
    /** The device's label. */
    LABEL("label", 3),
    /** What the network may do with the device's target (a storage bus's read and write access). */
    ACCESS("access", 4);

    private final String name;
    private final int order;

    DeviceTab(String name, int order) {
        this.name = name;
        this.order = order;
    }

    /** The tab's place in the column: lower first. Explicit, so the owner's order never depends on declaration. */
    public int order() {
        return order;
    }

    /** The lang key of the tab's title. */
    public String titleKey() {
        return "gui." + MaxtechStorage.MOD_ID + ".device_tab." + name;
    }
}
