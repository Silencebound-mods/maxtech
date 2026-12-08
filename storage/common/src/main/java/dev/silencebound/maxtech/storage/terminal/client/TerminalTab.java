package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * A button on the terminal screen's right edge that opens another screen over the same menu, such as the crafting jobs
 * or the stock keeper's rules. Register tabs with {@link TerminalTabs#register} from client setup; the terminal shows
 * the visible ones in registration order. The screen a tab opens usually extends {@link TerminalSubScreen}, which keeps
 * the terminal's menu open and goes back to the terminal on Escape, so its payloads can name the menu's container id.
 * Client only.
 *
 * @param id
 *            a unique id, for ordering and tests
 * @param icon
 *            a 16x16 GUI sprite drawn on the button, relative to {@code textures/gui/sprites/} (Storage's own are under
 *            {@code terminal/}, drawn by {@code storage/neoforge/src/textures/mtx_gui_icons.py})
 * @param title
 *            the tooltip
 * @param visible
 *            whether the tab shows for a menu (for example only for network terminals)
 * @param opener
 *            builds the screen; {@code parent} is the terminal screen to go back to
 * @param badge
 *            the tab's red or amber badge with its reason, null for none (B09 item 21d); read every frame, so it must
 *            hand out a cached badge
 * @param group
 *            the id of the {@link TerminalTabGroup} the tab belongs to, null for a tab of its own
 * @param order
 *            the tab's place among its group's tabs, lowest first
 */
public record TerminalTab(ResourceLocation id, ResourceLocation icon, Component title, Predicate<TerminalMenu> visible,
        Opener opener, Supplier<SideTabs.@Nullable Badge> badge, @Nullable ResourceLocation group, int order) {
    /** A tab without a badge. */
    public TerminalTab(ResourceLocation id, ResourceLocation icon, Component title, Predicate<TerminalMenu> visible,
            Opener opener) {
        this(id, icon, title, visible, opener, () -> null);
    }

    /** A tab that stands alone on the rail. */
    public TerminalTab(ResourceLocation id, ResourceLocation icon, Component title, Predicate<TerminalMenu> visible,
            Opener opener, Supplier<SideTabs.@Nullable Badge> badge) {
        this(id, icon, title, visible, opener, badge, null, 0);
    }

    /**
     * This tab as a member of {@code group} (see {@link TerminalTabGroup}): the rail shows one entry for the group and
     * its screens show the members as tabs along their top, in the order of {@code order}.
     */
    public TerminalTab inGroup(ResourceLocation group, int order) {
        return new TerminalTab(id, icon, title, visible, opener, badge, group, order);
    }

    /**
     * Builds a tab's screen; returns null when the tab instead asks the server for another menu (the universal
     * terminal's other screens), whose screen replaces the terminal's when it opens.
     */
    @FunctionalInterface
    public interface Opener {
        @Nullable
        Screen open(TerminalScreen parent, TerminalMenu menu);
    }

    /** The id of Storage's GUI sprite {@code terminal/<name>}. */
    public static ResourceLocation sprite(String name) {
        return MaxtechStorage.id("terminal/" + name);
    }
}
