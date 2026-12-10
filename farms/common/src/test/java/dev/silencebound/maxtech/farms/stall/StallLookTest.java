package dev.silencebound.maxtech.farms.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The room of an animal in the two stalls and how it stands in it (FM6 item 3e): every animal is drawn at its own size;
 * one that does not fit the normal stall goes in the big one.
 */
class StallLookTest {
    // Model sizes in blocks (width, length, height), measured from the vanilla models by StallModelFitTest in the
    // neoforge module (the parts an adult, unsaddled animal draws, at the renderer's scale).
    private static final float[] CHICKEN = {0.5F, 0.75F, 0.94F};
    private static final float[] COW = {0.75F, 1.5F, 1.56F};
    private static final float[] HORSE = {0.69F, 2.82F, 2.32F};
    private static final float[] SNIFFER = {1.56F, 3.75F, 2.06F};

    private static @Nullable StallSize smallest(float[] size) {
        return StallSize.smallestFor(size[0], size[1], size[2]);
    }

    @Test
    void theRoomsMatchTheStalls() {
        // Two or three blocks long, minus the gate's rail margin; between the posts; floor and bedding to the roof
        // panel.
        assertEquals((32 - 2.5F) / 16F, StallSize.NORMAL.maxLength(), 1e-4);
        assertEquals((48 - 2.5F) / 16F, StallSize.BIG.maxLength(), 1e-4);
        assertEquals((16 + 14 - 2F) / 16F, StallSize.NORMAL.maxHeight(), 1e-4);
        assertEquals((32 + 14 - 2F) / 16F, StallSize.BIG.maxHeight(), 1e-4);
        assertEquals(15.5F / 16F, StallSize.NORMAL.maxWidth(), 1e-4);
    }

    @Test
    void anAnimalGoesInTheSmallestStallItFits() {
        assertEquals(StallSize.NORMAL, smallest(CHICKEN));
        assertEquals(StallSize.NORMAL, smallest(COW));
        assertEquals(StallSize.BIG, smallest(HORSE));
        assertNull(smallest(SNIFFER), "too big for any stall");
        assertFalse(StallSize.NORMAL.fits(HORSE[0], HORSE[1], HORSE[2]));
        assertTrue(StallSize.BIG.fits(HORSE[0], HORSE[1], HORSE[2]));
    }

    @Test
    void theAnimalStandsInTheMiddleOfTheStallAndNeverNearerThanTheGate() {
        // The normal stall's middle is the edge between its blocks: half a block behind the front block's middle.
        assertEquals(0.5F, StallLook.standZ(StallSize.NORMAL, 1F), 1e-4, "a pig-sized animal stands in the middle");
        assertEquals(0.5F, StallLook.standZ(StallSize.NORMAL, 0.8F), 1e-4);
        assertEquals(1F, StallLook.standZ(StallSize.BIG, 1F), 1e-4, "the big stall's middle is its middle block");
        for (StallSize size : StallSize.values()) {
            for (float length : new float[]{0.5F, 1F, 1.5F, size.maxLength()}) {
                float centre = StallLook.standZ(size, length);
                float frontPixels = (centre - length / 2F) * 16F + 8F;
                float backPixels = (centre + length / 2F) * 16F + 8F;
                assertTrue(frontPixels >= StallLook.FRONT - 1e-3, "the head stays behind the gate: " + frontPixels);
                assertTrue(backPixels <= size.length() * 16F + 1e-3, "the rump stays inside: " + backPixels);
            }
        }
    }

    @Test
    void feetStandOnTheBedding() {
        assertEquals(2F, StallLook.FEET, "the floor plus the bedding");
    }

    @Test
    void signStandsOnTheGateBelowTheRail() {
        assertTrue(StallLook.SIGN_FRONT > 0 && StallLook.SIGN_FRONT < 0.2F, "close to the front");
        assertTrue(StallLook.SIGN_RISE * 16 < StallLook.GATE_TOP, "starts on the gate");
        assertTrue(StallLook.MARKER_RISE * 16 < StallLook.GATE_TOP, "marker starts on the gate");
        assertTrue(StallLook.SIGN_WIDTH_PIXELS / 80F < 1F, "a sign fits its block's width");
    }
}
