package dev.silencebound.maxtech.lib.api.client.hologram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HologramsTest {
    @AfterEach
    void reset() {
        Holograms.setLimits(() -> Holograms.DEFAULT_VIEW_DISTANCE, () -> Holograms.DEFAULT_MAX_PER_CHUNK);
        Holograms.beginFrame();
    }

    @Test
    void steadyOnceTheFlickerIsOver() {
        assertEquals(1F, Holograms.visibility(true, 100, 100 + Holograms.FLICKER_TICKS));
        assertEquals(0F, Holograms.visibility(false, 100, 100 + Holograms.FADE_TICKS));
        assertEquals(0F, Holograms.visibility(false, Long.MIN_VALUE, 5));
    }

    @Test
    void powerUpFlickersBeforeItSettles() {
        boolean dark = false;
        boolean partial = false;
        for (int t = 0; t < Holograms.FLICKER_TICKS; t++) {
            float visible = Holograms.visibility(true, 0, t + 0.5F);
            dark |= visible == 0F;
            partial |= visible > 0F && visible < 1F;
        }
        assertTrue(dark, "drops out at least once");
        assertTrue(partial, "ramps up");
    }

    @Test
    void switchingOffFadesOut() {
        assertTrue(Holograms.visibility(false, 0, 0.5F) > 0F, "still visible right after switching off");
        assertTrue(Holograms.visibility(false, 0, 4.5F) < Holograms.visibility(false, 0, 0.5F), "fades");
    }

    @Test
    void chunkCapCountsPerChunkAndFrame() {
        Holograms.setLimits(() -> 48, () -> 2);
        Holograms.beginFrame();
        assertTrue(Holograms.claim(1L));
        assertTrue(Holograms.claim(1L));
        assertFalse(Holograms.claim(1L), "third panel of chunk 1 is over the cap");
        assertTrue(Holograms.claim(2L), "other chunks have their own count");
        Holograms.beginFrame();
        assertTrue(Holograms.claim(1L), "a new frame starts again");
    }
}
