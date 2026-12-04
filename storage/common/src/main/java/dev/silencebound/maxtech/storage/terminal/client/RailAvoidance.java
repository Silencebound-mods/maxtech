package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import org.jspecify.annotations.Nullable;

/**
 * Keeps the terminal's rail clear of another mod's screen overlay, today FTB Library's sidebar buttons, which sit in a
 * window corner the player picks. A mod's compat registers a {@link Source}; the rail then moves up or down only when
 * the overlay would touch it. Without a source nothing moves. Client thread only.
 */
public final class RailAvoidance {
    private static @Nullable Source source;

    private RailAvoidance() {
    }

    /** A box in window coordinates. */
    public record Area(int x, int y, int width, int height) {
        boolean empty() {
            return width <= 0 || height <= 0;
        }
    }

    /** Where the overlay was last drawn; null or empty when it has not been yet. */
    @FunctionalInterface
    public interface Source {
        @Nullable
        Area area();
    }

    /** Registers the overlay to keep the rail clear of. */
    public static void register(Source overlay) {
        source = overlay;
    }

    /**
     * Whether an overlay is registered whose area is not known yet (it draws once a screen is open), so a rail laid out
     * now may have to move when it becomes known.
     */
    static boolean waiting() {
        Source overlay = source;
        if (overlay == null) {
            return false;
        }
        Area area = overlay.area();
        return area == null || area.empty();
    }

    /**
     * The y for a rail {@code width} by {@code height} at ({@code x}, {@code y}) in a window {@code screenHeight} tall.
     */
    static int railY(int x, int y, int width, int height, int screenHeight) {
        Source overlay = source;
        return overlay == null ? y : shifted(overlay.area(), x, y, width, height, screenHeight);
    }

    /**
     * Where the rail goes so that it keeps {@link LayoutCheck#MIN_GAP} from {@code overlay}: unchanged when they do not
     * come that close or when the rail would not fit anywhere else. Below the overlay when it hangs from the top half
     * of the window, above it when it stands in the bottom half.
     */
    static int shifted(@Nullable Area overlay, int x, int y, int width, int height, int screenHeight) {
        if (overlay == null || overlay.empty()) {
            return y;
        }
        int gap = LayoutCheck.MIN_GAP;
        boolean apartX = x + width + gap <= overlay.x() || overlay.x() + overlay.width() + gap <= x;
        boolean apartY = y + height + gap <= overlay.y() || overlay.y() + overlay.height() + gap <= y;
        if (apartX || apartY) {
            return y;
        }
        int below = overlay.y() + overlay.height() + gap;
        int above = overlay.y() - gap - height;
        boolean overlayLow = overlay.y() * 2 + overlay.height() > screenHeight;
        int first = overlayLow ? above : below;
        int second = overlayLow ? below : above;
        if (first >= 0 && first + height <= screenHeight) {
            return first;
        }
        return second >= 0 && second + height <= screenHeight ? second : y;
    }
}
