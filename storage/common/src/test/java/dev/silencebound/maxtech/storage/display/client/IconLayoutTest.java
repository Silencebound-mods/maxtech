package dev.silencebound.maxtech.storage.display.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import org.junit.jupiter.api.Test;

class IconLayoutTest {
    /** The icon follows the text height while the area allows it, and is capped by the area. */
    @Test
    void sizeFollowsTextAndStaysInArea() {
        assertEquals(0.2F, IconLayout.size(0.2F, 4F, 2F), 1e-6F);
        // 1x1: area about 0.7 x 0.55, text 0.23 tall: capped by the width share
        assertEquals(0.175F, IconLayout.size(0.23F, 0.7F, 0.55F), 1e-6F);
        // 4x2: area 3.7 x 1.5, text 0.63 tall: follows the text
        assertEquals(0.63F, IconLayout.size(0.63F, 3.7F, 1.5F), 1e-6F);
        assertTrue(IconLayout.size(5F, 1F, 1F) <= 0.25F);
    }

    /** Larger screens give larger icons. */
    @Test
    void scalesWithScreen() {
        float one = IconLayout.size(0.23F, 0.7F, 0.55F);
        float two = IconLayout.size(0.23F, 1.7F, 0.55F);
        float four = IconLayout.size(0.63F, 3.7F, 1.5F);
        assertTrue(one <= two && two < four);
    }

    @Test
    void reserveAndCentre() {
        assertEquals(0F, IconLayout.reserve(0F));
        assertEquals(1.25F, IconLayout.reserve(1F), 1e-6F);
        assertEquals(1.1F, IconLayout.y(1F, 0.4F, 0.2F), 1e-6F);
    }

    /** Every mode but the ticker gives an item count an icon slot, and the title row's one has a size at every wall. */
    @Test
    void everyStyleHasAnIconSlot() {
        float[][] screens = {{1F, 1F}, {2F, 1F}, {4F, 2F}};
        for (DisplayMode mode : DisplayMode.values()) {
            IconLayout.Place place = IconLayout.place(mode, DisplaySourceKind.ITEM_COUNT);
            if (mode == DisplayMode.TICKER) {
                assertEquals(IconLayout.Place.NONE, place);
                continue;
            }
            assertTrue(place != IconLayout.Place.NONE, "no icon for " + mode);
            for (float[] screen : screens) {
                float small = Math.min(screen[0], screen[1]);
                float label = Math.clamp(0.09F * small, 0.07F, 0.3F);
                assertTrue(IconLayout.labelSize(label, screen[0] - 0.2F) > 0, "title icon of " + mode);
            }
        }
        assertEquals(IconLayout.Place.VALUE, IconLayout.place(DisplayMode.BIG, DisplaySourceKind.ITEM_COUNT));
        assertEquals(IconLayout.Place.LABEL, IconLayout.place(DisplayMode.LINE, DisplaySourceKind.ITEM_COUNT));
        // A mode the source does not draw falls back to the plain value, with its icon beside it.
        assertEquals(IconLayout.Place.VALUE, IconLayout.place(DisplayMode.GRID, DisplaySourceKind.ITEM_COUNT));
    }

    /** The tag icon moves on every cycle tick count and wraps over the held items. */
    @Test
    void cyclesThroughHeldItems() {
        assertEquals(0, ScreenIcon.index(0F, 3));
        assertEquals(0, ScreenIcon.index(ScreenIcon.CYCLE_TICKS - 0.5F, 3));
        assertEquals(1, ScreenIcon.index(ScreenIcon.CYCLE_TICKS, 3));
        assertEquals(0, ScreenIcon.index(ScreenIcon.CYCLE_TICKS * 3, 3));
        assertEquals(0, ScreenIcon.index(500F, 1));
    }
}
