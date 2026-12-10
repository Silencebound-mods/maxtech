package dev.silencebound.maxtech.farms.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The stall's idle moves (FM6 item 3e): deterministic per stall, calm most of the time, out of step along a row. */
class StallIdleTest {
    private static final int SECONDS = 20 * 120;

    @Test
    void sameSeedAndTimeGiveTheSameAngles() {
        for (float t = 0; t < SECONDS; t += 3.7F) {
            assertEquals(StallIdle.headYaw(t, 42), StallIdle.headYaw(t, 42));
            assertEquals(StallIdle.headPitch(t, 42, false), StallIdle.headPitch(t, 42, false));
        }
    }

    @Test
    void anglesStayInTheirRanges() {
        for (int seed = 0; seed < 20; seed++) {
            for (float t = 0; t < SECONDS; t += 1.3F) {
                assertTrue(Math.abs(StallIdle.headYaw(t, seed)) <= StallIdle.TURN_DEGREES + 1e-3);
                float pitch = StallIdle.headPitch(t, seed, seed % 2 == 0);
                assertTrue(pitch >= 0 && pitch <= StallIdle.DOWN_DEGREES + 1e-3, "pitch " + pitch);
            }
        }
    }

    @Test
    void mostOfTheTimeTheAnimalRestsAndAllMovesHappen() {
        int still = 0;
        int total = 0;
        boolean turnedLeft = false;
        boolean turnedRight = false;
        boolean lowered = false;
        for (float t = 0; t < SECONDS * 5; t += 1F) {
            float yaw = StallIdle.headYaw(t, 7);
            float pitch = StallIdle.headPitch(t, 7, false);
            total++;
            if (yaw == 0F && pitch == 0F) {
                still++;
            }
            turnedLeft |= yaw > 10;
            turnedRight |= yaw < -10;
            lowered |= pitch > 10;
        }
        assertTrue(still > total * 0.6, "calm most of the time: " + still + " of " + total);
        assertTrue(turnedLeft && turnedRight && lowered, "every move comes up");
    }

    @Test
    void stallsOfARowAreOutOfStep() {
        int differing = 0;
        for (float t = 0; t < SECONDS; t += 5F) {
            if (StallIdle.headYaw(t, 1) != StallIdle.headYaw(t, 2)
                    || StallIdle.headPitch(t, 1, false) != StallIdle.headPitch(t, 2, false)) {
                differing++;
            }
        }
        assertNotEquals(0, differing);
        assertNotEquals(StallIdle.period(1), StallIdle.period(2), "periods differ by seed");
    }

    @Test
    void aChickenPecksSeveralTimesInAMove() {
        float start = 0;
        while (StallIdle.headPitch(start, 3, true) < 1F) {
            start += 0.25F;
        }
        int peaks = 0;
        float previous = 0;
        boolean rising = false;
        for (float t = start; t < start + StallIdle.MOVE_TICKS; t += 0.25F) {
            float pitch = StallIdle.headPitch(t, 3, true);
            if (rising && pitch < previous) {
                peaks++;
            }
            rising = pitch > previous;
            previous = pitch;
        }
        assertEquals(3, peaks, "three pecks");
    }
}
