package dev.silencebound.maxtech.storage.crafting.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ReplanTimerTest {
    @Test
    void firesOnceAfterTheDelay() {
        ReplanTimer timer = new ReplanTimer(3);
        timer.arm();
        assertFalse(timer.tick(false));
        assertFalse(timer.tick(false));
        assertFalse(timer.tick(false));
        assertTrue(timer.tick(false));
        assertFalse(timer.armed());
        assertFalse(timer.tick(false));
    }

    /** The amount changes again while the first plan runs: the second plan is sent once, after the answer. */
    @Test
    void waitsForThePlanInFlightThenSendsTheLatestOnce() {
        ReplanTimer timer = new ReplanTimer(2);
        timer.arm();
        timer.tick(false);
        timer.tick(false);
        assertTrue(timer.tick(false));
        timer.arm();
        for (int i = 0; i < 10; i++) {
            assertFalse(timer.tick(true), "no plan while one is in flight");
            assertTrue(timer.armed(), "still due, so Start stays off");
        }
        assertTrue(timer.tick(false), "sent when the answer is in");
        assertFalse(timer.tick(false), "only once");
    }

    @Test
    void cancelDisarms() {
        ReplanTimer timer = new ReplanTimer(1);
        timer.arm();
        timer.cancel();
        assertFalse(timer.armed());
        assertFalse(timer.tick(false));
        assertFalse(timer.tick(false));
    }
}
