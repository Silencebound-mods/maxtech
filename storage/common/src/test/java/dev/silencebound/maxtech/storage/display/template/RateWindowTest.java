package dev.silencebound.maxtech.storage.display.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The samples behind a template's rates: change per minute over the window, old samples dropped. */
class RateWindowTest {
    @Test
    void nothingBeforeASpan() {
        RateWindow window = new RateWindow(1200);
        assertEquals(0, window.perMinute(50, 0));
        window.sample(50, 0);
        assertEquals(0, window.perMinute(50, 0));
    }

    @Test
    void readyOnlyWithASpan() {
        RateWindow window = new RateWindow(1200);
        assertFalse(window.ready(0));
        window.sample(50, 100);
        assertFalse(window.ready(100));
        assertTrue(window.ready(120));
        window.clear();
        assertFalse(window.ready(120));
    }

    @Test
    void changePerMinute() {
        RateWindow window = new RateWindow(1200);
        window.sample(0, 0);
        assertEquals(60, window.perMinute(30, 600));
        assertEquals(-120, window.perMinute(-60, 600));
    }

    @Test
    void samplesOutsideTheWindowAreDropped() {
        RateWindow window = new RateWindow(1200);
        // Ten items per minute for five minutes, then nothing for two minutes.
        for (long t = 0; t <= 6000; t += 75) {
            window.sample(t / 120, t);
        }
        for (long t = 6075; t <= 8400; t += 75) {
            window.sample(50, t);
        }
        assertEquals(0, window.perMinute(50, 8400));
        long span = window.span(8400);
        assertTrue(span >= 1200 && span < 1200 + 2 * 75, "span " + span);
    }

    @Test
    void afterAGapOnlyTheNewestTwoStay() {
        RateWindow window = new RateWindow(1200);
        window.sample(0, 0);
        window.sample(100, 600);
        window.sample(1000, 5000);
        assertEquals(100, window.oldest());
        assertEquals(4400, window.span(5000));
    }

    @Test
    void stepsAreASixteenthOfTheWindow() {
        RateWindow window = new RateWindow(1600);
        window.sample(0, 0);
        window.sample(99, 50);
        // The second sample came before a step (100 ticks) passed and was not kept.
        assertEquals(0, window.oldest());
        assertEquals(50, window.span(50));
    }

    @Test
    void timeGoingBackStartsOver() {
        RateWindow window = new RateWindow(1200);
        window.sample(0, 1000);
        window.sample(10, 100);
        assertEquals(10, window.oldest());
        assertEquals(0, window.span(100));
    }
}
