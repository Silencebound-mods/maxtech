package dev.silencebound.maxtech.lib.api.style;

import org.jetbrains.annotations.ApiStatus;

/**
 * A mod's colours for the Accent look (ADR-0016): the panel edge and lit faces, the gauge gradient and the text. The
 * frame itself (panel, slots) and the status colours come from the player's GUI theme, the same for every mod, so all
 * MaxTech screens read as one set; the widgets fit a mod's theme to the GUI theme (light, high contrast) before
 * drawing. {@link #LIB} is Lib's teal, which Storage uses; an addon passes its own theme to the widgets and to the
 * theme overloads of {@code lib.api.client.gui.Accent} (Farms uses a mint accent). Colours are ARGB. Immutable; any
 * thread.
 *
 * @param accent
 *            the panel edge and the edge of hovered and lit faces
 * @param accentDim
 *            the fill of hovered and lit faces
 * @param barTop
 *            the bright end of the gauge gradient
 * @param barBottom
 *            the dark end of the gauge gradient
 * @param text
 *            body text and button labels
 * @param heading
 *            headings, links and live values on a dark panel
 */
@ApiStatus.Experimental
public record AccentTheme(int accent, int accentDim, int barTop, int barBottom, int text, int heading) {
    /**
     * Lib's own theme: teal on graphite. Its values equal the dark theme's palette constants of {@code Accent} (a unit
     * test keeps them equal); they are repeated here so this package stays free of client code.
     */
    public static final AccentTheme LIB = new AccentTheme(0xFF3FC3E0, 0xFF1C5660, 0xFF46B2BD, 0xFF294C86, 0xFF9FD3D9,
            0xFF46B2BD);
}
