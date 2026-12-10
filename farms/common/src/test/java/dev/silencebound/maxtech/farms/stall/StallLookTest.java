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

    private static void assertFits(float width, float height, float scale) {
        assertTrue(width * PIXEL * scale <= StallLook.MAX_WIDTH + 1e-4, "width");
        assertTrue(height * PIXEL * scale <= StallLook.MAX_HEIGHT + 1e-4, "height");
        assertTrue(scale <= 1F, "never bigger than life");
    }

    // Model sizes in pixels (width, length, height) as measured from the vanilla models.
    private static final float[] CHICKEN = {8, 13, 18};
    private static final float[] RABBIT = {6, 8, 6};
    private static final float[] PIG = {10, 20, 16};
    private static final float[] GOAT = {10, 20, 22};
    private static final float[] SHEEP = {10, 24, 24};
    private static final float[] COW = {12, 24, 26};
    private static final float[] HORSE = {10, 34, 32};

    private static float scale(float[] size) {
        return scale(size[0], size[1], size[2]);
    }

    /** The drawn length, in blocks. */
    private static float length(float[] size) {
        return size[1] * PIXEL * scale(size);
    }

    private static float height(float[] size) {
        return size[2] * PIXEL * scale(size);
    }

    @Test
    void smallAnimalsAreCappedBelowTheMediumOnes() {
        assertEquals(StallLook.SMALL_SCALE, scale(CHICKEN), 1e-4, "chicken");
        assertEquals(StallLook.SMALL_SCALE, scale(RABBIT), 1e-4, "rabbit");
        assertTrue(length(CHICKEN) < length(PIG), "a chicken is drawn shorter than a pig");
        assertTrue(height(CHICKEN) < height(PIG) + 0.3F);
        assertTrue(length(RABBIT) < length(CHICKEN));
    }

    @Test
    void mediumAnimalsStayNearLifeSize() {
        float pig = scale(PIG);
        assertTrue(pig > 0.7F && pig < 0.85F, "pig " + pig);
        assertFits(10, 16, pig);
        float goat = scale(GOAT);
        assertTrue(goat > 0.7F && goat < 0.85F, "goat " + goat);
    }

    @Test
    void cowComesToAboutSevenTenths() {
        float cow = scale(COW);
        assertTrue(cow > 0.65F && cow < 0.75F, "cow " + cow);
        assertFits(12, 26, cow);
        assertEquals(cow, scale(SHEEP), 1e-4, "a sheep is as long as a cow");
    }

    @Test
    void horseIsDrawnBiggerThanTheCow() {
        float horse = scale(HORSE);
        assertTrue(horse > 0.55F && horse < 0.7F, "horse " + horse);
        assertFits(10, 32, horse);
        assertTrue(length(HORSE) > length(COW) * 1.15F, "longer than a cow");
        assertTrue(height(HORSE) > height(COW) * 1.05F, "taller than a cow");
    }

    @Test
    void drawnSizeNeverShrinksWithLifeSize() {
        float previous = 0;
        for (float length = 0.1F; length < 4F; length += 0.05F) {
            float drawn = StallLook.drawnLength(length);
            assertTrue(drawn > previous, "at " + length);
            previous = drawn;
        }
    }

    @Test
    void tallAndWideModelsAreHeldInTheRoom() {
        float tall = scale(8, 8, 80);
        assertFits(8, 80, tall);
        assertEquals(StallLook.MAX_HEIGHT, 80 * PIXEL * tall, 1e-4);
        float wide = scale(40, 10, 10);
        assertFits(40, 10, wide);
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
            assertTrue(backPixels <= 16F + 9F, "the rump stays near the back wall");
        }
    }
}
