package dev.silencebound.maxtech.farms.mineral;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import org.junit.jupiter.api.Test;

/** The B1 cluster bonus (owner 2026-12-11): +1 % per vat after the first, at most +10 %, by default. */
class MineralClusterTest {
    @Test
    void bonusBySize() {
        assertEquals(0, MineralCluster.bonusPercent(1, 1, 10), "alone");
        assertEquals(1, MineralCluster.bonusPercent(2, 1, 10), "two");
        assertEquals(5, MineralCluster.bonusPercent(6, 1, 10), "six");
        assertEquals(10, MineralCluster.bonusPercent(11, 1, 10), "eleven reach the cap");
        assertEquals(10, MineralCluster.bonusPercent(500, 1, 10), "capped");
        assertEquals(0, MineralCluster.bonusPercent(6, 0, 10), "off per block");
        assertEquals(0, MineralCluster.bonusPercent(6, 1, 0), "off by the cap");
        assertEquals(1000, MineralCluster.bonusPercent(Integer.MAX_VALUE, 100, 1000), "no overflow");
    }

    @Test
    void bonusRaisesYield() {
        long certain = CycleNumbers.CERTAIN_YIELD;
        assertEquals(certain, MineralCluster.withBonus(certain, 0), "no bonus");
        assertEquals(certain * 105 / 100, MineralCluster.withBonus(certain, 5), "+5 %");
        assertEquals(certain * 2, MineralCluster.withBonus(certain, 100), "+100 %");
    }
}
