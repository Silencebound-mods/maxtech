package dev.silencebound.maxtech.farms.rack;

/**
 * How far a plot's plant has grown, as the client works it out for drawing: the tray sends a mode and, while growing,
 * the cycle and its phase (the next roll's game time modulo the cycle), the same way the mineral vat's panel does, so a
 * plot that keeps its cadence sends nothing from one cycle to the next.
 */
public final class PlotGrowth {
    /** Nothing grows: a seedling is shown. */
    public static final int YOUNG = 0;
    /** The cycle runs: the plant grows from the cycle's start to its end. */
    public static final int GROWING = 1;
    /** The plant waits grown (the hub's output is full). */
    public static final int FULL = 2;

    private PlotGrowth() {
    }

    /** The growth from 0 to 1 at {@code time} (game time plus the partial tick). */
    public static float progress(int mode, int cycleTicks, long phase, double time) {
        if (mode == FULL) {
            return 1F;
        }
        if (mode != GROWING || cycleTicks <= 0 || phase < 0) {
            return 0F;
        }
        long whole = (long) Math.floor(time);
        double remaining = Math.floorMod(phase - whole, (long) cycleTicks) - (time - whole);
        return (float) Math.min(1.0, Math.max(0.0, 1.0 - remaining / cycleTicks));
    }
}
