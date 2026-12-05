package dev.silencebound.maxtech.farms.bench;

/**
 * How an experiment's MU and medium spread over its run: after {@code done} of {@code ticks} ticks it has drawn
 * {@code total * done / ticks} (rounded down), so the steps add up to the total exactly, whatever their sizes and
 * however often the run paused. Pure; any thread.
 */
public final class BenchCosts {
    private BenchCosts() {
    }

    /**
     * What a run of {@code ticks} ticks that draws {@code total} in all has drawn after {@code done} ticks; never
     * overflows for any non-negative total.
     *
     * @throws IllegalArgumentException
     *             for {@code ticks} below 1, {@code done} outside 0 to {@code ticks} or a negative total
     */
    public static long drawnAfter(long total, int ticks, int done) {
        if (ticks < 1 || done < 0 || done > ticks || total < 0) {
            throw new IllegalArgumentException("Bad run: " + total + " over " + ticks + " ticks, " + done + " done");
        }
        // Split so no product leaves a long: (total % ticks) * done < ticks * ticks.
        return total / ticks * done + total % ticks * done / ticks;
    }

    /** What the step from {@code from} to {@code to} ticks of the run draws. */
    public static long step(long total, int ticks, int from, int to) {
        return drawnAfter(total, ticks, to) - drawnAfter(total, ticks, from);
    }
}
