package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import org.junit.jupiter.api.Test;

class CellAmountTest {
    /** An upper bound of the vanilla font: 6 pixels per glyph (digits and capitals), 2 for the dot. */
    private static int width(String label) {
        int width = 0;
        for (int i = 0; i < label.length(); i++) {
            width += label.charAt(i) == '.' ? 2 : 6;
        }
        return width;
    }

    @Test
    void shortLabelsKeepTheUsualScaleAndFitTheIcon() {
        for (long amount = 1; amount > 0 && amount < Long.MAX_VALUE / 7; amount = amount * 7 + 3) {
            String label = AmountFormat.compact(amount);
            float scale = CellAmount.scaleFor(width(label));
            assertEquals(CellAmount.SCALE, scale, 0.0001F, label);
            assertTrue(width(label) * scale <= CellAmount.MAX_WIDTH, label);
        }
    }

    @Test
    void longLabelsShrinkToFit() {
        String exact = AmountFormat.full(999_999);
        float scale = CellAmount.scaleFor(width(exact));
        assertTrue(scale < CellAmount.SCALE);
        assertTrue(width(exact) * scale <= CellAmount.MAX_WIDTH + 0.001F);
    }
}
