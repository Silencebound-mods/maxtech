package dev.silencebound.maxtech.farms.lab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** A boosted cycle is shorter by the speed percent, never under a tick; the fill is a clamped whole percent. */
class CycleNumbersTest {
    @Test
    void boostShortensTheCycle() {
        assertEquals(200, CycleNumbers.boosted(400, 200));
        assertEquals(133, CycleNumbers.boosted(400, 300));
        assertEquals(400, CycleNumbers.boosted(400, 100));
        assertEquals(1, CycleNumbers.boosted(20, 10_000));
    }

    @Test
    void fillPercent() {
        assertEquals(50, CycleNumbers.fillPercent(8000, 16_000));
        assertEquals(59, CycleNumbers.fillPercent(9599, 16_000));
        assertEquals(100, CycleNumbers.fillPercent(16_000, 16_000));
        assertEquals(0, CycleNumbers.fillPercent(0, 16_000));
        assertEquals(0, CycleNumbers.fillPercent(100, 0));
    }
}
