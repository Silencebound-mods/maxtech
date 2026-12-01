package dev.silencebound.maxtech.storage.tool.universal.client;

import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.terminal.client.TerminalTab;
import dev.silencebound.maxtech.storage.terminal.client.TerminalTabs;
import dev.silencebound.maxtech.storage.tool.universal.UniversalMode;
import dev.silencebound.maxtech.storage.tool.universal.UniversalSwitch;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/**
 * The universal terminal's screen switch on the client: the terminal rail lists the crafting grid and the uplink as
 * screens of their own, only on a terminal opened from a universal terminal; the grid's and the uplink's screens get a
 * column of buttons left of their panel for the other two screens. Each asks the server ({@link UniversalSwitch}),
 * which opens the other menu. Client only.
 */
public final class UniversalScreens {
    /** Gap between the button column and the panel. */
    private static final int GAP = 4;

    private UniversalScreens() {
    }

    /** Registers the rail rows; client setup. */
    public static void init() {
        // Stand-in icons until the rail's own sprites for these screens exist.
        tab(UniversalMode.CRAFTING, "tab_grid");
        tab(UniversalMode.UPLINK, "tab_export");
    }

    private static void tab(UniversalMode mode, String sprite) {
        TerminalTabs.registerOwn(new TerminalTab(MaxtechStorage.id("universal_" + mode.name().toLowerCase(Locale.ROOT)),
                TerminalTab.sprite(sprite), Component.translatable(mode.key()), menu -> menu.universal(),
                (parent, menu) -> {
                    UniversalSwitch.request(menu.containerId, mode);
                    return null;
                }));
    }

    /**
     * Adds a button for each mode but {@code current} in a column left of the panel at {@code leftPos}, {@code topPos},
     * for the menu {@code containerId}.
     */
    public static void addButtons(Font font, int leftPos, int topPos, int containerId, UniversalMode current,
            Consumer<AccentButton> add) {
        int width = 0;
        for (UniversalMode mode : UniversalMode.values()) {
            width = Math.max(width, AccentButton.width(font, Component.translatable(mode.key())));
        }
        int y = topPos;
        for (UniversalMode mode : UniversalMode.values()) {
            if (mode == current) {
                continue;
            }
            add.accept(new AccentButton(leftPos - GAP - width, y, width, AccentButton.HEIGHT,
                    Component.translatable(mode.key()), () -> UniversalSwitch.request(containerId, mode)));
            y += AccentButton.HEIGHT + 2;
        }
    }
}
