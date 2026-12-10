package dev.silencebound.maxtech.farms.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StallCrowdTest {
    private static int drawn(StallCrowd crowd, long row, double[] distances, int cap, long frame) {
        int drawn = 0;
        for (double d : distances) {
            if (crowd.admit(row, d, cap, frame)) {
                drawn++;
            }
        }
        return drawn;
    }

    @Test
    void firstFrameDrawsEveryStallThenOnlyTheNearest() {
        StallCrowd crowd = new StallCrowd();
        double[] row = {100, 4, 36, 16, 64, 1};
        assertEquals(6, drawn(crowd, 1, row, 3, 1), "no history: all draw");
        assertEquals(3, drawn(crowd, 1, row, 3, 2), "the three nearest");
        for (double d : new double[]{1, 4, 16}) {
            assertTrue(crowd.admit(1, d, 3, 3), "near stall " + d);
        }
        assertFalse(crowd.admit(1, 36, 3, 3));
    }

    @Test
    void rowsAreCountedApart() {
        StallCrowd crowd = new StallCrowd();
        drawn(crowd, 1, new double[]{1, 2, 3, 4}, 2, 1);
        drawn(crowd, 2, new double[]{10, 20, 30, 40}, 2, 1);
        assertEquals(2, drawn(crowd, 1, new double[]{1, 2, 3, 4}, 2, 2));
        assertEquals(2, drawn(crowd, 2, new double[]{10, 20, 30, 40}, 2, 2));
    }

    @Test
    void aRowSeenAgainAfterAGapStartsFresh() {
        StallCrowd crowd = new StallCrowd();
        drawn(crowd, 1, new double[]{1, 2, 3, 4}, 2, 1);
        assertEquals(4, drawn(crowd, 1, new double[]{1, 2, 3, 4}, 2, 9));
    }

    @Test
    void aSmallRowDrawsAll() {
        StallCrowd crowd = new StallCrowd();
        drawn(crowd, 1, new double[]{1, 2}, 8, 1);
        assertEquals(2, drawn(crowd, 1, new double[]{1, 2}, 8, 2));
    }

    @Test
    void stallsOfOneRowShareAKeyAndRowsDiffer() {
        assertEquals(StallCrowd.rowKey(3, 64, 10, 0), StallCrowd.rowKey(9, 64, 10, 0), "same z, same facing");
        assertEquals(StallCrowd.rowKey(10, 64, 3, 1), StallCrowd.rowKey(10, 64, 9, 1), "same x, same facing");
        assertNotEquals(StallCrowd.rowKey(3, 64, 10, 0), StallCrowd.rowKey(3, 64, 12, 2), "the opposite row");
        assertNotEquals(StallCrowd.rowKey(3, 64, 10, 0), StallCrowd.rowKey(3, 66, 10, 0), "another layer");
        assertNotEquals(StallCrowd.rowKey(-3, 64, -10, 0), StallCrowd.rowKey(3, 64, 10, 0), "negative coordinates");
    }
}
