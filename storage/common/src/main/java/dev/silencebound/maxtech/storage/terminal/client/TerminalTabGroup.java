package dev.silencebound.maxtech.storage.terminal.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Terminal tabs that share one rail entry (owner 2026-12-01): the rail shows the group's icon and label, a click opens
 * the group's last used tab (or the first), and each member screen shows the members as tabs along its top. A
 * {@link TerminalTab} joins a group with {@link TerminalTab#inGroup}. Client only.
 *
 * @param id
 *            a unique id, kept per player for the last used tab
 * @param icon
 *            a 16x16 GUI sprite for the rail entry
 * @param title
 *            the group's name, on the entry's tooltip and as the title tab of its screens
 * @param label
 *            the short name on the rail entry
 */
public record TerminalTabGroup(ResourceLocation id, ResourceLocation icon, Component title, Component label) {
}
