package dev.silencebound.maxtech.farms.lab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Cost scales with the kills rolled and the class percent, a short lab pays what fits, and huge costs stay in range.
 */
class RollCostTest {
    @Test
    void costScalesWithKills() {
        assertEquals(100, RollCost.scaled(100, 1));
        assertEquals(200, RollCost.scaled(100, 2));
        assertEquals(800, RollCost.scaled(200, 4));
        assertEquals(0, RollCost.scaled(100, 0));
        assertEquals(0, RollCost.scaled(0, 5));
    }

    @Test
    void costSaturates() {
        assertEquals(Long.MAX_VALUE, RollCost.scaled(Long.MAX_VALUE / 2, 3));
        assertEquals(Long.MAX_VALUE, RollCost.forSpecimen(Long.MAX_VALUE / 2, 3, 150));
        // Too big to multiply first: divided first, so it is exact to the hundred.
        assertEquals(Long.MAX_VALUE / 200 / 100 * 400, RollCost.forSpecimen(Long.MAX_VALUE / 200, 1, 400));
    }

    @Test
    void classPercentScalesTheCost() {
        assertEquals(100, RollCost.forSpecimen(100, 1, 100));
        assertEquals(150, RollCost.forSpecimen(100, 1, 150));
        assertEquals(400, RollCost.forSpecimen(100, 1, 400));
        // Twice the kills cost twice as much in every class.
        assertEquals(300, RollCost.forSpecimen(100, 2, 150));
        assertEquals(1600, RollCost.forSpecimen(200, 2, 400));
        // Rounded down; a free class or a free roll costs nothing.
        assertEquals(1, RollCost.forSpecimen(1, 1, 150));
        assertEquals(0, RollCost.forSpecimen(100, 1, 0));
        assertEquals(0, RollCost.forSpecimen(0, 1, 400));
    }

    @Test
    void fitsWhatIsLeft() {
        assertTrue(RollCost.fits(0, 100, 100));
        assertTrue(RollCost.fits(100, 150, 250));
        assertFalse(RollCost.fits(100, 151, 250));
        assertFalse(RollCost.fits(0, 100, 99));
        assertFalse(RollCost.fits(0, 1, -5));
        // A free cost always fits, a huge one never overflows into fitting.
        assertTrue(RollCost.fits(500, 0, 0));
        assertFalse(RollCost.fits(Long.MAX_VALUE - 1, Long.MAX_VALUE, Long.MAX_VALUE));
    }
}
