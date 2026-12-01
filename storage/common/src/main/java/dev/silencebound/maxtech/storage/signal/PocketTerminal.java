package dev.silencebound.maxtech.storage.signal;

/**
 * An item that opens the item terminal over its bound network by the wireless terminal's rules
 * ({@link WirelessTerminalItem#reach}): the wireless terminal and the universal terminal. Both bind with
 * {@code maxtech_storage:wireless_link}, hold their charge in {@code maxtech_storage:wireless_energy} and pay
 * {@code signal.wireless.energyPerOperation} per operation. Lookups of a carried terminal ask for this type.
 */
public interface PocketTerminal {
}
