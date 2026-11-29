package dev.silencebound.maxtech.farms.vat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Normal never boosts, Boost always does, Auto boosts above the high mark, stops below the low one, and holds between.
 */
class RateModeTest {
    private static final int ABOVE = 60;
    private static final int BELOW = 40;

    @Test
    void normalAndBoostIgnoreTheTank() {
        for (int fill = 0; fill <= 100; fill += 10) {
            assertFalse(RateMode.NORMAL.boosts(true, fill, ABOVE, BELOW));
            assertTrue(RateMode.BOOST.boosts(false, fill, ABOVE, BELOW));
        }
    }

    @Test
    void autoBoostsAboveTheHighMark() {
        assertTrue(RateMode.AUTO.boosts(false, 61, ABOVE, BELOW));
        assertTrue(RateMode.AUTO.boosts(false, 100, ABOVE, BELOW));
        assertFalse(RateMode.AUTO.boosts(false, 60, ABOVE, BELOW));
    }

    @Test
    void autoDropsBelowTheLowMark() {
        assertFalse(RateMode.AUTO.boosts(true, 39, ABOVE, BELOW));
        assertFalse(RateMode.AUTO.boosts(true, 0, ABOVE, BELOW));
        assertTrue(RateMode.AUTO.boosts(true, 40, ABOVE, BELOW));
    }

    @Test
    void autoHoldsBetweenTheMarks() {
        for (int fill = BELOW; fill <= ABOVE; fill++) {
            assertTrue(RateMode.AUTO.boosts(true, fill, ABOVE, BELOW), "boosting at " + fill);
            assertFalse(RateMode.AUTO.boosts(false, fill, ABOVE, BELOW), "normal at " + fill);
        }
    }

    @Test
    void lockMapsToItsMode() {
        assertNull(RateLock.OFF.mode());
        assertEquals(RateMode.NORMAL, RateLock.NORMAL.mode());
        assertEquals(RateMode.BOOST, RateLock.BOOST.mode());
        assertEquals(RateMode.AUTO, RateLock.AUTO.mode());
    }
}
