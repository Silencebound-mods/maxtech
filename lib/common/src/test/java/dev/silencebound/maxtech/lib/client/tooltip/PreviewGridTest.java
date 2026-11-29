package dev.silencebound.maxtech.lib.client.tooltip;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PreviewGridTest {
    @Test
    void sixToARow() {
        assertEquals(1, PreviewGrid.columns(1));
        assertEquals(6, PreviewGrid.columns(6));
        assertEquals(6, PreviewGrid.columns(12));
        assertEquals(1, PreviewGrid.rows(6));
        assertEquals(2, PreviewGrid.rows(7));
        assertEquals(2, PreviewGrid.rows(12));
        assertEquals(3 * PreviewGrid.CELL, PreviewGrid.width(3));
        assertEquals(6 * PreviewGrid.CELL, PreviewGrid.width(9));
    }

    @Test
    void cellsStepByEighteenUnderAPixel() {
        assertEquals(0, PreviewGrid.x(0));
        assertEquals(1, PreviewGrid.y(0));
        assertEquals(5 * 18, PreviewGrid.x(5));
        assertEquals(0, PreviewGrid.x(6));
        assertEquals(1 + 18, PreviewGrid.y(6));
        assertEquals(1 + 18, PreviewGrid.height(3, false));
        assertEquals(1 + 2 * 18 + ClientRowTooltip.LINE, PreviewGrid.height(8, true), "the more line under it");
    }

    @Test
    void amountsAreShort() {
        assertEquals("64", PreviewGrid.format(64, false));
        assertEquals("1.2k", PreviewGrid.format(1234, false));
        assertEquals("16B", PreviewGrid.format(16_000, true));
        assertEquals("1.5kB", PreviewGrid.format(1_500_000, true));
        assertEquals("500m", PreviewGrid.format(500, true));
    }
}
