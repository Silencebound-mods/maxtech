package dev.silencebound.maxtech.lib.api.text;

import org.jetbrains.annotations.ApiStatus;

/**
 * The kind of a {@link TooltipBuilder#bar bar} under a tooltip line, which sets its look: storage is a cyan bar in
 * segments, energy (MU) an amber bar, progress a bar in the tooltip's accent colour (green without an accent). Fluids
 * have their own {@link TooltipBuilder#fluidBar fluid bar}.
 */
@ApiStatus.Experimental
public enum TooltipBar {
    /** Bytes or items used of a capacity: cyan, in segments. */
    STORAGE(0xFF3FC3E0, true),
    /** Energy stored, in MU: amber. */
    ENERGY(0xFFF0AA3C, false),
    /** Work done of a whole: the accent's bright colour, or green. */
    PROGRESS(0xFF5CE08A, false);

    private final int argb;
    private final boolean segmented;

    TooltipBar(int argb, boolean segmented) {
        this.argb = argb;
        this.segmented = segmented;
    }

    /** The fill colour (ARGB); a progress bar in a tooltip with an accent takes the accent's instead. */
    public int argb() {
        return argb;
    }

    /** Whether the bar is drawn in segments. */
    public boolean segmented() {
        return segmented;
    }
}
