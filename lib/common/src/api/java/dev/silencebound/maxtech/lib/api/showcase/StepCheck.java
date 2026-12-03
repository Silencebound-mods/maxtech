package dev.silencebound.maxtech.lib.api.showcase;

import org.jetbrains.annotations.ApiStatus;

/**
 * The smoke test's check of one checklist step, driven by code: it does what the step says (or looks at the result) and
 * answers {@link StepResult#pass()}, {@link StepResult#fail} or {@link StepResult#waiting()}. A waiting check is called
 * again each tick, with {@code ticks} counting up from 0, until it passes or fails or {@link #TIMEOUT_TICKS} pass,
 * which fails the step. Server thread.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface StepCheck {
    /** How long a step may wait before the smoke test fails it. */
    int TIMEOUT_TICKS = 200;

    /**
     * Checks the step on {@code pad}, the station's pad built fresh for the test.
     *
     * @param pad
     *            the station's pad
     * @param ticks
     *            ticks since the step started, 0 on the first call
     * @return the step's result
     */
    StepResult check(StationPad pad, int ticks);
}
