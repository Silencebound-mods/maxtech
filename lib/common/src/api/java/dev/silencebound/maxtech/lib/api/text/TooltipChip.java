package dev.silencebound.maxtech.lib.api.text;

import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * One chip of a {@link TooltipBuilder#chips chip row}: a short text in a frame of its colour, on a darkened fill of
 * that colour, with an optional {@link TooltipIcon} glyph before it, drawn in the chip's colour (the glyph's own colour
 * is not used). Text-only views get the text in the chip's colour. Immutable; any thread.
 */
@ApiStatus.Experimental
public final class TooltipChip {
    private final Component text;
    private final int argb;
    private final @Nullable TooltipIcon icon;

    private TooltipChip(Component text, int rgb, @Nullable TooltipIcon icon) {
        this.text = text;
        this.argb = 0xFF000000 | rgb;
        this.icon = icon;
    }

    /** A chip with {@code text} in {@code rgb} (RGB; any alpha is ignored). */
    public static TooltipChip of(Component text, int rgb) {
        return new TooltipChip(text, rgb, null);
    }

    /** A chip with {@code icon} and {@code text}, both in {@code rgb} (RGB; any alpha is ignored). */
    public static TooltipChip of(TooltipIcon icon, Component text, int rgb) {
        return new TooltipChip(text, rgb, icon);
    }

    /** The chip's text. */
    public Component text() {
        return text;
    }

    /** The chip's colour as opaque ARGB. */
    public int argb() {
        return argb;
    }

    /** The glyph before the text; empty for none. */
    public Optional<TooltipIcon> icon() {
        return Optional.ofNullable(icon);
    }
}
