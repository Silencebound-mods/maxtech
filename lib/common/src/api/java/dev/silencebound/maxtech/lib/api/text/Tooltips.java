package dev.silencebound.maxtech.lib.api.text;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.function.Consumer;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * Item tooltips in the MaxTech look: sections in a fixed order, stat rows with icons, bars, state lines, Shift and Ctrl
 * detail levels and, with a theme, the frame in the mod's accent colour (a client option). Use it from
 * {@code appendHoverText}:
 *
 * <pre>{@code
 * Tooltips.builder(AccentTheme.LIB)
 *         .bar(TooltipBar.STORAGE, Component.translatable(BYTES_KEY, used, total), used, total)
 *         .stat(TooltipIcon.KINDS, Component.translatable(KINDS_KEY, kinds))
 *         .detail(TooltipDetail.SHIFT, b -> b.section(TooltipSection.ABOUT).line(parts)).appendTo(lines);
 * }</pre>
 *
 * Every row is a plain text line too, so text-only views (search, Jade, the server, other mods that read lines) see all
 * of it; on the client Lib draws those lines richer. Any thread; the builders are not thread-safe.
 */
@ApiStatus.Experimental
public final class Tooltips {
    private static volatile @Nullable Consumer<TooltipLayout> client;

    private Tooltips() {
    }

    /** A tooltip in vanilla's frame. */
    public static TooltipBuilder builder() {
        return new TooltipBuilder(null);
    }

    /** A tooltip drawn in {@code theme}'s accent frame while the client's option for it is on (the default). */
    public static TooltipBuilder builder(AccentTheme theme) {
        return new TooltipBuilder(theme);
    }

    /**
     * Lib's client takes the layouts tooltips are built from here; without it (a server) they are text alone. Called by
     * Lib once on the client.
     */
    @ApiStatus.Internal
    public static void bindClient(Consumer<TooltipLayout> sink) {
        client = sink;
    }

    static void offer(TooltipLayout layout) {
        Consumer<TooltipLayout> sink = client;
        if (sink != null) {
            sink.accept(layout);
        }
    }
}
