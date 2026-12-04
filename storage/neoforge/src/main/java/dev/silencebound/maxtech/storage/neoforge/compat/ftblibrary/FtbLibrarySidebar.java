package dev.silencebound.maxtech.storage.neoforge.compat.ftblibrary;

import dev.ftb.mods.ftblibrary.sidebar.SidebarGroupGuiButton;
import dev.silencebound.maxtech.storage.terminal.client.RailAvoidance;
import net.minecraft.client.renderer.Rect2i;

/**
 * Keeps the terminal rail clear of FTB Library's sidebar buttons, which it draws in a window corner on every screen.
 * Installed by {@code MaxtechStorageClient} only behind {@code ModList.isLoaded("ftblibrary")}. FTB publishes the area
 * it drew last ({@code lastDrawnArea}, set when it builds its button for a screen), so the first terminal opened in a
 * session may not know it yet and then leaves the rail where it is.
 */
public final class FtbLibrarySidebar {
    public static final String MOD_ID = "ftblibrary";

    private FtbLibrarySidebar() {
    }

    public static void install() {
        RailAvoidance.register(() -> {
            Rect2i drawn = SidebarGroupGuiButton.lastDrawnArea;
            return drawn == null
                    ? null
                    : new RailAvoidance.Area(drawn.getX(), drawn.getY(), drawn.getWidth(), drawn.getHeight());
        });
    }
}
