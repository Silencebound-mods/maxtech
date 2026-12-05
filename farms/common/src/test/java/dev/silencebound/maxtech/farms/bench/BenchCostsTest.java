package dev.silencebound.maxtech.farms.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** An experiment's MU and medium drawn step by step add up to the total exactly. */
class BenchCostsTest {
    @Test
    void stepsAddUpToTheTotal() {
        long[] totals = {0, 1, 7, 1000, 20_000, 999_999_999_999L, Long.MAX_VALUE};
        int[] tickCounts = {1, 3, 20, 1200, 7919};
        int[] stepSizes = {1, 7, 20};
        for (long total : totals) {
            for (int ticks : tickCounts) {
                for (int size : stepSizes) {
                    long drawn = 0;
                    for (int done = 0; done < ticks; done += size) {
                        drawn += BenchCosts.step(total, ticks, done, Math.min(ticks, done + size));
                    }
                    assertEquals(total, drawn, total + " over " + ticks + " in steps of " + size);
                }
            }
        }
    }

    @Test
    void drawsInProportion() {
        assertEquals(500L, BenchCosts.drawnAfter(1000, 100, 50));
        assertEquals(0L, BenchCosts.drawnAfter(1000, 100, 0));
        assertEquals(333L, BenchCosts.drawnAfter(1000, 3, 1), "rounded down");
        assertEquals(1000L, BenchCosts.step(1000, 100, 0, 100));
    }

    @Test
    void refusesBadRuns() {
        assertThrows(IllegalArgumentException.class, () -> BenchCosts.drawnAfter(1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> BenchCosts.drawnAfter(1, 10, 11));
        assertThrows(IllegalArgumentException.class, () -> BenchCosts.drawnAfter(-1, 10, 1));
    }
}
