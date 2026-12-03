package dev.silencebound.maxtech.lib.client.logic;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;

/**
 * Where the node editor's parts go on a screen {@code width} by {@code height} units: the top bar, the palette on the
 * left, the canvas with the why line under it in the middle and the host's settings panel on the right. Plain
 * arithmetic, so it can be checked with {@link LayoutCheck} in JUnit.
 *
 * @param width
 *            the screen's width in units
 * @param height
 *            the screen's height in units
 * @param paletteWidth
 *            the palette's width, from its measured rows ({@link NodeCanvas#paletteWidth})
 * @param panelWidth
 *            the settings panel's width
 */
public record EditorLayout(int width, int height, int paletteWidth, int panelWidth) {
    /** The narrowest layout; a wide palette widens it, so text is never cut to fit a fixed size. */
    public static final int DESIGN_WIDTH = 400;
    public static final int DESIGN_HEIGHT = 240;
    /** The top bar's height. */
    public static final int BAR = 16;
    /** The room between parts. */
    public static final int GAP = 2;
    public static final int PALETTE_MIN = 90;
    public static final int PALETTE_MAX = 150;
    public static final int MIN_CANVAS = 180;
    public static final int PANEL_WIDTH = 116;
    /** The settings panel's width when the window has room: item search, chips and value pickers need it. */
    public static final int PANEL_WIDE = 150;
    /** The why line's height under the canvas. */
    public static final int WHY_HEIGHT = 12;

    /** The layout of a screen {@code width} by {@code height} with a palette {@code paletteWidth} wide. */
    public static EditorLayout of(int width, int height, int paletteWidth) {
        // The panel grows where the canvas keeps its room anyway (it pans).
        int panel = width - paletteWidth - PANEL_WIDE - GAP * 4 >= MIN_CANVAS + 40 ? PANEL_WIDE : PANEL_WIDTH;
        return new EditorLayout(width, height, paletteWidth, panel);
    }

    /** The narrowest screen in units that fits a palette {@code paletteWidth} wide. */
    public static int designWidth(int paletteWidth) {
        return Math.max(DESIGN_WIDTH, paletteWidth + PANEL_WIDTH + MIN_CANVAS + GAP * 4);
    }

    /** The palette. */
    public LayoutCheck.Box palette() {
        return new LayoutCheck.Box("palette", GAP, BAR, paletteWidth, height - BAR - GAP);
    }

    /** The settings panel. */
    public LayoutCheck.Box panel() {
        return new LayoutCheck.Box("panel", width - panelWidth - GAP, BAR, panelWidth, height - BAR - GAP);
    }

    /** The canvas column: the canvas's frame and the why line under it. */
    public LayoutCheck.Box canvas() {
        int left = GAP * 2 + paletteWidth;
        return new LayoutCheck.Box("canvas", left, BAR, width - left - panelWidth - GAP * 2, height - BAR - GAP);
    }

    /** The canvas inside its frame: what pans. */
    public LayoutCheck.Box view() {
        LayoutCheck.Box canvas = canvas();
        return new LayoutCheck.Box("view", canvas.x() + 1, BAR + 1, canvas.width() - 2,
                height - BAR - GAP - WHY_HEIGHT - 3);
    }
}
