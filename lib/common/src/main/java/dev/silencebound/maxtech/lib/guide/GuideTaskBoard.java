package dev.silencebound.maxtech.lib.guide;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;

/**
 * The guide tasks each mod shows its player, by mod id, for the {@code <GuideTasks />} guide tag: a title, a line on
 * what to do and whether the player has done it. A mod sets its list when the server sends it; the tag reads it each
 * time a page is opened, since GuideME compiles a page on every load. Lists are replaced whole, never changed in place.
 * Client side; the map is concurrent because the network thread may hand a list over.
 */
public final class GuideTaskBoard {
    /** One task as the guide shows it. */
    public record Line(Component title, Component text, boolean done) {
    }

    private static final Map<String, List<Line>> LINES = new ConcurrentHashMap<>();

    private GuideTaskBoard() {
    }

    /** Shows {@code lines} for the guide of mod {@code modId}, replacing what it showed. */
    public static void set(String modId, List<Line> lines) {
        LINES.put(modId, List.copyOf(lines));
    }

    /** The tasks shown for mod {@code modId}; empty when it set none (outside a world). */
    public static List<Line> get(String modId) {
        return LINES.getOrDefault(modId, List.of());
    }

    /** Forgets every list, as on leaving a world. */
    public static void clear() {
        LINES.clear();
    }
}
