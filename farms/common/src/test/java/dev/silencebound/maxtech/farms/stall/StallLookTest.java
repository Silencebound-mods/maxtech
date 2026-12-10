package dev.silencebound.maxtech.farms.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The room of an animal in a stall and how it stands in it (FM6 item 3e): every animal that fits is drawn at full size,
 * only an oversized one is scaled, to the one scale that fits.
 */
class StallLookTest {
    // Model sizes in blocks (width, length, height), measured from the vanilla models by StallModelFitTest in the
    // neoforge module.
    private static final float[] CHICKEN = {0.5F, 0.75F, 0.94F};
    private static final float[] PIG = {0.63F, 1.5F, 1F};
    private static final float[] COW = {0.75F, 1.5F, 1.56F};
    private static final float[] GOAT = {0.69F, 1.55F, 1.63F};
    private static final float[] HORSE = {0.69F, 2.82F, 2.32F};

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
    void fittingAnimalsAreDrawnAtFullSize() {
        assertEquals(1F, scale(CHICKEN));
        assertEquals(1F, scale(PIG));
        assertEquals(1F, scale(COW));
        assertEquals(1F, scale(GOAT));
    }

    @Test
    void theHorseDoesNotFitAndIsScaledByItsLength() {
        float horse = scale(HORSE);
        assertEquals(StallLook.MAX_LENGTH / HORSE[1], horse, 1e-4);
        assertTrue(HORSE[2] * horse <= StallLook.MAX_HEIGHT + 1e-4);
    }

    @Test
    void anOversizedAnimalIsScaledToFitAndNoMore() {
        // A camel-sized model: 2.4 blocks tall, 1.4 wide, 3 long.
        float scale = StallLook.fit(1.4F, 3F, 2.4F);
        assertTrue(scale < 1F, "scaled down");
        assertTrue(1.4F * scale <= StallLook.MAX_WIDTH + 1e-4);
        assertTrue(3F * scale <= StallLook.MAX_LENGTH + 1e-4);
        assertTrue(2.4F * scale <= StallLook.MAX_HEIGHT + 1e-4);
        boolean touches = Math.abs(1.4F * scale - StallLook.MAX_WIDTH) < 1e-4
                || Math.abs(3F * scale - StallLook.MAX_LENGTH) < 1e-4
                || Math.abs(2.4F * scale - StallLook.MAX_HEIGHT) < 1e-4;
        assertTrue(touches, "scaled by the tightest limit only");
        float tall = StallLook.fit(0.5F, 0.5F, 4F);
        assertEquals(StallLook.MAX_HEIGHT / 4F, tall, 1e-4);
        float wide = StallLook.fit(2F, 0.5F, 0.5F);
        assertEquals(StallLook.MAX_WIDTH / 2F, wide, 1e-4);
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
