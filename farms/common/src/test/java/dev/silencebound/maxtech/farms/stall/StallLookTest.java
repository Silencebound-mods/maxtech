package dev.silencebound.maxtech.farms.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The scale that fits an animal's model into a stall (FM6 item 3e) with the vanilla models' measured sizes. */
class StallLookTest {
    private static final float PIXEL = 1F / 16F;

    private static float scale(float width, float length, float height) {
        return StallLook.fit(width * PIXEL, length * PIXEL, height * PIXEL);
    }

    private static void assertFits(float width, float length, float height, float scale) {
        assertTrue(length * PIXEL * scale <= StallLook.MAX_LENGTH + 1e-4, "length");
        assertTrue(width * PIXEL * scale <= StallLook.MAX_WIDTH + 1e-4, "width");
        assertTrue(height * PIXEL * scale <= StallLook.MAX_HEIGHT + 1e-4, "height");
        assertTrue(scale <= 1F, "never bigger than life");
    }

    @Test
    void smallAnimalsStayLifeSize() {
        assertEquals(1F, scale(8, 13, 18), "chicken");
        assertEquals(1F, scale(6, 8, 6), "rabbit");
    }

    @Test
    void mediumAnimalsStayNearLifeSize() {
        float pig = scale(10, 20, 16);
        assertTrue(pig > 0.65F && pig < 0.8F, "pig " + pig);
        assertFits(10, 20, 16, pig);
    }

    @Test
    void cowComesToAboutTwoThirds() {
        float cow = scale(12, 24, 26);
        assertTrue(cow > 0.55F && cow < 0.65F, "cow " + cow);
        assertFits(12, 24, 26, cow);
    }

    @Test
    void horseFitsTheCell() {
        float horse = scale(10, 34, 32);
        assertTrue(horse > 0.38F && horse < 0.5F, "horse " + horse);
        assertFits(10, 34, 32, horse);
    }

    @Test
    void tallAndWideModelsAreHeldInTheRoom() {
        float tall = scale(8, 8, 80);
        assertFits(8, 8, 80, tall);
        assertEquals(StallLook.MAX_HEIGHT, 80 * PIXEL * tall, 1e-4);
        float wide = scale(40, 10, 10);
        assertFits(40, 10, 10, wide);
    }

    @Test
    void signStandsOnTheGateBelowTheRail() {
        float gateFront = StallLook.GATE_RAIL_DEPTH * PIXEL;
        assertTrue(StallLook.SIGN_FRONT > 0 && StallLook.SIGN_FRONT < 0.2F, "close to the front");
        assertTrue(StallLook.SIGN_RISE * 16 < StallLook.GATE_TOP, "starts on the gate");
        assertTrue(StallLook.MARKER_RISE * 16 < StallLook.GATE_TOP, "marker starts on the gate");
        assertTrue(StallLook.SIGN_WIDTH_PIXELS / 80F < 1F, "a sign fits its block's width");
        assertTrue(gateFront < 0.2F);
    }

    @Test
    void feetStandOnTheBeddingAndTheHeadStaysBehindTheGate() {
        assertEquals(2F, StallLook.FEET, "the floor plus the bedding");
        for (float[] size : new float[][]{{8, 13, 18}, {10, 20, 16}, {12, 24, 26}, {10, 34, 32}}) {
            float scale = scale(size[0], size[1], size[2]);
            float length = size[1] * PIXEL;
            float centre = StallLook.standZ(scale, length);
            float frontPixels = (centre - scale * length / 2F) * 16F + 8F;
            assertEquals(StallLook.FRONT, frontPixels, 1e-3, "the front stands behind the gate's rail");
            assertTrue(frontPixels > StallLook.GATE_RAIL_DEPTH, "the head stays behind the gate");
            float backPixels = (centre + scale * length / 2F) * 16F + 8F;
            assertTrue(backPixels <= 16F + 1.5F, "the tail ends about at the back wall");
        }
    }
}
