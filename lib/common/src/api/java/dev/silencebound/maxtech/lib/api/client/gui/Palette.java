package dev.silencebound.maxtech.lib.api.client.gui;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import org.jetbrains.annotations.ApiStatus;

/**
 * The colours of one {@link GuiTheme} that are the same for every mod: the panel, slots, plain text and the status
 * colours. A mod's own colours (accent, gauge, body text) come from its {@link AccentTheme}, fitted to the theme by
 * {@link #fit}. Read the current one with {@link Accent#palette()}. Colours are ARGB. Immutable; any thread.
 *
 * @param outline
 *            dark rims (status dots, tag text)
 * @param panel
 *            the panel fill
 * @param slot
 *            the fill of slots, wells and idle button faces
 * @param slotEdge
 *            the one-pixel edge of slots, wells, bars and idle button faces
 * @param slotShade
 *            the inset line along a slot's top and left inside edge
 * @param label
 *            secondary text: labels, subtitles, disabled button labels
 * @param dim
 *            text and marks that are switched off
 * @param bright
 *            text under the mouse (a link, a clickable word)
 * @param hoverFill
 *            a faint fill over a hovered list row (translucent)
 * @param amber
 *            warnings
 * @param red
 *            errors
 * @param green
 *            running, done, fine
 * @param gold
 *            values the player can change in place
 */
@ApiStatus.Experimental
public record Palette(int outline, int panel, int slot, int slotEdge, int slotShade, int label, int dim, int bright,
        int hoverFill, int amber, int red, int green, int gold) {
    /** The dark theme: flat graphite with teal, the look MaxTech screens have always had, made flat. */
    public static final Palette DARK = new Palette(0xFF0C0E10, 0xFF22272B, 0xFF171A1D, 0xFF3A4248, 0xFF111315,
            0xFF8A9AA3, 0xFF4A5257, 0xFFE4F6F8, 0x14FFFFFF, 0xFFE0A030, 0xFFD8504A, 0xFF55C46A, 0xFFE3C15A);
    /**
     * The light theme: vanilla's grey panel with lighter slots so text reads in them, dark text and darker status
     * colours.
     */
    public static final Palette LIGHT = new Palette(0xFF373737, 0xFFC6C6C6, 0xFFB0B0B0, 0xFF555555, 0xFF9A9A9A,
            0xFF404040, 0xFF6E6E6E, 0xFF000000, 0x30FFFFFF, 0xFF5C3700, 0xFF7A120E, 0xFF114519, 0xFF4F3C00);
    /** The high contrast theme: black panels, white edges and text, full-strength status colours. */
    public static final Palette HIGH_CONTRAST = new Palette(0xFFFFFFFF, 0xFF000000, 0xFF000000, 0xFFFFFFFF, 0xFF000000,
            0xFFD8D8D8, 0xFFA8A8A8, 0xFFFFFF00, 0x40FFFF00, 0xFFFFC040, 0xFFFF7070, 0xFF60FF80, 0xFFFFE45C);

    /** The contrast an accent line or edge needs against the panel. */
    public static final double LINE_CONTRAST = 3.0;
    /** The contrast text needs against what it is drawn on in the dark and light themes (WCAG AA). */
    public static final double TEXT_CONTRAST = 4.5;
    /** The contrast text and lines need in the high contrast theme (WCAG AAA). */
    public static final double HIGH_CONTRAST_TEXT = 7.0;

    /**
     * {@code theme} fitted to {@code look}: unchanged in the dark theme; in the light theme its accent and heading are
     * darkened until they read on the grey panel, its body text is near-black and its lit faces are a pale tint of the
     * accent; in high contrast its accent is lightened to {@link #HIGH_CONTRAST_TEXT} against black, text is white and
     * gauges are the plain accent. Fitting a fitted theme changes nothing. Allocates; cache the result
     * ({@link Accent#theme(AccentTheme)} does).
     */
    public static AccentTheme fit(AccentTheme theme, GuiTheme look) {
        return switch (look) {
            case DARK -> theme;
            case LIGHT -> {
                Palette p = LIGHT;
                int accent = darkenTo(theme.accent(), p.panel(), LINE_CONTRAST);
                int heading = darkenTo(theme.heading(), p.panel(), TEXT_CONTRAST);
                yield new AccentTheme(accent, mix(accent, 0xFFFFFFFF, 0.65F), theme.barTop(), theme.barBottom(),
                        0xFF2B2B2B, heading);
            }
            case HIGH_CONTRAST -> {
                int accent = lightenTo(theme.accent(), 0xFF000000, HIGH_CONTRAST_TEXT);
                int heading = lightenTo(theme.heading(), 0xFF000000, HIGH_CONTRAST_TEXT);
                yield new AccentTheme(accent, mix(accent, 0xFF000000, 0.75F), accent, accent, 0xFFFFFFFF, heading);
            }
        };
    }

    /** The WCAG contrast ratio of two opaque colours, from 1 (same) to 21 (black on white). */
    public static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** The WCAG relative luminance of an opaque colour, 0 to 1. */
    public static double luminance(int argb) {
        return 0.2126 * linear(argb >> 16 & 0xFF) + 0.7152 * linear(argb >> 8 & 0xFF) + 0.0722 * linear(argb & 0xFF);
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** {@code colour} mixed toward black in small steps until it has {@code ratio} against {@code on}. */
    static int darkenTo(int colour, int on, double ratio) {
        int out = colour | 0xFF000000;
        for (int i = 0; i < 40 && contrast(out, on) < ratio; i++) {
            out = mix(out, 0xFF000000, 0.08F);
        }
        return out;
    }

    /** {@code colour} mixed toward white in small steps until it has {@code ratio} against {@code on}. */
    static int lightenTo(int colour, int on, double ratio) {
        int out = colour | 0xFF000000;
        for (int i = 0; i < 40 && contrast(out, on) < ratio; i++) {
            out = mix(out, 0xFFFFFFFF, 0.08F);
        }
        return out;
    }

    /** {@code from} moved toward {@code to} by {@code t} (0 to 1), opaque. */
    static int mix(int from, int to, float t) {
        return Accent.blend(from, to, t);
    }
}
