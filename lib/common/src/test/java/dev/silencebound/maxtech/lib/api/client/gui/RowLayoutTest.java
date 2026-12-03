package dev.silencebound.maxtech.lib.api.client.gui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Rows advance by each piece's width and the gap, and share a short row so the widest pieces give way first. */
class RowLayoutTest {
    @Test
    void piecesAdvanceByTheirWidthAndTheGap() {
        RowLayout row = new RowLayout(10, 3);
        assertEquals(0, row.used());
        assertEquals(10, row.next(40));
        assertEquals(53, row.next(20));
        assertEquals(76, row.x());
        assertEquals(63, row.used(), "the gap after the last piece is not used");
        row.skip(5);
        assertEquals(81, row.next(0));
        assertEquals(16, row.room(100));
        assertEquals(0, row.room(50), "never negative");
        assertEquals(0, row.start(0, 2).next(10));
        assertEquals(12, row.next(10));
        RowLayout spaced = RowLayout.at(0);
        spaced.next(5);
        assertEquals(5 + LayoutCheck.MIN_GAP, spaced.x(), "the default gap is the layout check's minimum");
    }

    @Test
    void aRowThatFitsGetsWhatItWants() {
        int[] out = new int[3];
        assertEquals(64, RowLayout.share(100, 2, new int[]{20, 30, 10}, new int[]{8, 8, 8}, out));
        assertArrayEquals(new int[]{20, 30, 10}, out);
    }

    @Test
    void theWidestPiecesGiveWayFirst() {
        int[] out = new int[3];
        // Wants 10 + 60 + 40 and 4 px of gaps in 80: the two wide ones meet at one width, the short one stays whole.
        assertEquals(80, RowLayout.share(80, 2, new int[]{10, 60, 40}, new int[]{8, 8, 8}, out));
        assertArrayEquals(new int[]{10, 33, 33}, out);
        // An odd pixel goes to the first piece that was cut.
        assertEquals(81, RowLayout.share(81, 2, new int[]{10, 60, 40}, new int[]{8, 8, 8}, out));
        assertArrayEquals(new int[]{10, 34, 33}, out);
    }

    @Test
    void piecesStopAtTheirMinimum() {
        int[] out = new int[2];
        assertEquals(52, RowLayout.share(40, 2, new int[]{30, 60}, new int[]{20, 30}, out),
                "too narrow even for the minimums: wider than the room");
        assertArrayEquals(new int[]{20, 30}, out);
        assertEquals(0, RowLayout.share(10, 2, new int[0], new int[0], new int[0]));
        assertThrows(IllegalArgumentException.class, () -> RowLayout.share(10, 2, new int[1], new int[2], new int[1]));
    }

    @Test
    void framesShrinkToTheWindowWithinBounds() {
        assertEquals(460, RowLayout.frame(1000, 460, 304, 460, 8));
        assertEquals(384, RowLayout.frame(400, 460, 304, 460, 8), "a margin each side");
        assertEquals(304, RowLayout.frame(310, 460, 304, 460, 8), "never below the minimum");
        assertEquals(300, RowLayout.frame(300, 460, 304, 460, 8), "unless the window is smaller");
        assertEquals(200, RowLayout.frame(1000, 460, 100, 200, 8), "never above the cap");
    }
}
