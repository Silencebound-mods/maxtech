package dev.silencebound.maxtech.storage.display.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
