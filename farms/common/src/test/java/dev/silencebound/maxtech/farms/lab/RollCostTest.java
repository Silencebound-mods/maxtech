package dev.silencebound.maxtech.farms.lab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Cost scales with the kills rolled, a short lab rolls what it can pay, and free or huge costs stay in range. */
class RollCostTest {
    @Test
    void costScalesWithKills() {
        assertEquals(100, RollCost.scaled(100, 1));
        assertEquals(200, RollCost.scaled(100, 2));
        assertEquals(800, RollCost.scaled(200, 4));
        assertEquals(0, RollCost.scaled(100, 0));
        assertEquals(0, RollCost.scaled(0, 5));
    }

    @Test
    void costSaturates() {
        assertEquals(Long.MAX_VALUE, RollCost.scaled(Long.MAX_VALUE / 2, 3));
    }

    @Test
    void enoughForAll() {
        assertEquals(3, RollCost.affordable(3, 1, 100, 300, 200, 600));
    }

    @Test
    void shortOfNutrientRollsWhatItCanPay() {
        assertEquals(2, RollCost.affordable(5, 1, 100, 299, 200, 10_000));
        assertEquals(0, RollCost.affordable(5, 1, 100, 99, 200, 10_000));
    }

    @Test
    void shortOfMuRollsWhatItCanPay() {
        assertEquals(1, RollCost.affordable(5, 1, 100, 10_000, 200, 399));
    }

    @Test
    void killsPerSpecimenMultiplyTheCost() {
        // Two kills each cost 200 mB and 400 MU per specimen.
        assertEquals(2, RollCost.affordable(5, 2, 100, 400, 200, 10_000));
        assertEquals(1, RollCost.affordable(5, 2, 100, 10_000, 200, 799));
    }

    @Test
    void freeRollsAreBoundByTheSpecimens() {
        assertEquals(4, RollCost.affordable(4, 1, 0, 0, 0, 0));
        assertEquals(0, RollCost.affordable(0, 1, 100, 1000, 200, 1000));
    }

    @Test
    void negativeStockPaysNothing() {
        assertEquals(0, RollCost.affordable(3, 1, 100, -5, 200, 1000));
    }
}
