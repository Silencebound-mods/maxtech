package dev.silencebound.maxtech.storage.tool.settings;

import dev.silencebound.maxtech.lib.api.security.Owned;

/**
 * A device whose settings the settings card can copy and paste onto another device of the same kind (M6e). Devices
 * implement it with one method that hands out their {@link DeviceSettings}; block and part forms of a device give the
 * same kind, so a card copied from a port block pastes onto a port part. Settings only: never contents such as stock,
 * speed cards or a world device's tool, which would duplicate items. Server thread.
 */
public interface SettingsCopyable extends Owned {
    /** This device's settings as the card reads and writes them; may be built on each call. */
    DeviceSettings copyableSettings();

    /**
     * Whether network snapshots match this device by its card kind and restore its settings the card's way. Devices
     * that joined the card after snapshots kept them their own way (sensors, stock keepers, drives) answer false, so
     * snapshots taken before still match and restore unchanged.
     */
    default boolean snapshotByCardKind() {
        return true;
    }
}
