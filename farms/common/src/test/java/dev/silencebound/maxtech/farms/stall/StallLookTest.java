package dev.silencebound.maxtech.farms.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The room of an animal in a stall and how it stands in it (FM6 item 3e): every animal is drawn at one shared scale,
 * the largest at which the horse fits; only a model that does not fit even then gets a smaller own scale.
 */
class StallLookTest {
    // Model sizes in blocks (width, length, height), measured from the vanilla models by StallModelFitTest in the
    // neoforge module (the parts an adult, unsaddled animal draws, at the renderer's scale).
    private static final float[] CHICKEN = {0.5F, 0.75F, 0.94F};
    private static final float[] PIG = {0.63F, 1.5F, 1F};
    private static final float[] COW = {0.75F, 1.5F, 1.56F};
    private static final float[] GOAT = {0.69F, 1.55F, 1.63F};
    private static final float[] HORSE = {0.69F, 2.82F, 2.32F};
    private static final float[] SNIFFER = {1.56F, 3.75F, 2.06F};

    private static float scale(float[] size) {
        return StallLook.fit(size[0], size[1], size[2]);
    }

    @Test
    void theRoomMatchesTheStall() {
        // 32 px long, minus the back wall and the gate's rail margin; 14 px between the walls; floor and bedding to the
        // roof panel.
        assertEquals((32 - 1 - 2.5F) / 16F, StallLook.MAX_LENGTH, 1e-4);
        assertEquals(14F / 16F, StallLook.MAX_WIDTH, 1e-4);
        assertEquals((16 + 14 - 2F) / 16F, StallLook.MAX_HEIGHT, 1e-4);
    }

    @Test
    void everyFittingAnimalSharesOneScale() {
        for (float[] size : new float[][]{CHICKEN, PIG, COW, GOAT, HORSE}) {
            assertEquals(StallLook.SHARED_SCALE, scale(size), 1e-6);
        }
    }

    @Test
    void theSharedScaleIsTheLargestAtWhichTheHorseFits() {
        float shared = StallLook.SHARED_SCALE;
        assertTrue(HORSE[1] * shared <= StallLook.MAX_LENGTH + 1e-4, "length");
        assertTrue(HORSE[0] * shared <= StallLook.MAX_WIDTH + 1e-4, "width");
        assertTrue(HORSE[2] * shared <= StallLook.MAX_HEIGHT + 1e-4, "height");
        // One more hundredth and the horse's length goes through the back wall.
        assertTrue(HORSE[1] * (shared + 0.01F) > StallLook.MAX_LENGTH, "no larger scale fits the horse");
    }

    @Test
    void aModelThatDoesNotFitEvenThenGetsItsOwnSmallerScale() {
        float sniffer = scale(SNIFFER);
        assertTrue(sniffer < StallLook.SHARED_SCALE, "scaled below the shared scale: " + sniffer);
        assertTrue(SNIFFER[1] * sniffer <= StallLook.MAX_LENGTH + 1e-4);
        assertTrue(SNIFFER[0] * sniffer <= StallLook.MAX_WIDTH + 1e-4);
        assertTrue(SNIFFER[2] * sniffer <= StallLook.MAX_HEIGHT + 1e-4);
        assertEquals(StallLook.MAX_HEIGHT / 4F, StallLook.fit(0.5F, 0.5F, 4F), 1e-4, "a very tall one, by its height");
        assertEquals(StallLook.MAX_WIDTH / 2F, StallLook.fit(2F, 0.5F, 0.5F), 1e-4, "a very wide one, by its width");
    }

    @Test
    void theAnimalStandsInTheMiddleOfTheStallAndNeverNearerThanTheGate() {
        // The stall's middle is the edge between the two blocks: half a block behind the front block's middle.
        assertEquals(0.5F, StallLook.standZ(1F, 1F), 1e-4, "a pig-sized animal stands in the middle");
        assertEquals(0.5F, StallLook.standZ(1F, 0.8F), 1e-4);
        for (float length : new float[]{0.5F, 1F, 1.5F, StallLook.MAX_LENGTH}) {
            float centre = StallLook.standZ(1F, length);
            float frontPixels = (centre - length / 2F) * 16F + 8F;
            float backPixels = (centre + length / 2F) * 16F + 8F;
            assertTrue(frontPixels >= StallLook.FRONT - 1e-3, "the head stays behind the gate: " + frontPixels);
            assertTrue(backPixels <= 32F - StallLook.WALL + 1e-3, "the rump stays inside the back wall: " + backPixels);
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
