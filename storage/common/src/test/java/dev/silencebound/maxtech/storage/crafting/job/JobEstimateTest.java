package dev.silencebound.maxtech.storage.crafting.job;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The CPU view's time-left estimate and elapsed time. */
class JobEstimateTest {
    @Test
    void paceOfTheCraftsSoFar() {
        assertEquals(300, JobEstimate.ticksLeft(100, 4, 1), "one of four in 100 ticks: 300 more");
        assertEquals(100, JobEstimate.ticksLeft(300, 4, 3));
        assertEquals(34, JobEstimate.ticksLeft(100, 4, 3), "rounded up");
    }

    @Test
    void doneAndUnknown() {
        assertEquals(0, JobEstimate.ticksLeft(100, 4, 4), "all done");
        assertEquals(0, JobEstimate.ticksLeft(-1, 0, 0), "nothing to craft");
        assertEquals(JobEstimate.UNKNOWN, JobEstimate.ticksLeft(100, 4, 0), "nothing done yet");
        assertEquals(JobEstimate.UNKNOWN, JobEstimate.ticksLeft(-1, 4, 2), "start unknown");
    }

    @Test
    void noOverflow() {
        assertEquals(Long.MAX_VALUE, JobEstimate.ticksLeft(Long.MAX_VALUE / 2, Long.MAX_VALUE, 1));
    }

    @Test
    void elapsed() {
        assertEquals(-1, JobEstimate.elapsed(JobRun.NO_TIME, 500), "saved before start times were kept");
        assertEquals(200, JobEstimate.elapsed(300, 500));
        assertEquals(0, JobEstimate.elapsed(600, 500), "a clock behind the start reads 0");
    }
}
