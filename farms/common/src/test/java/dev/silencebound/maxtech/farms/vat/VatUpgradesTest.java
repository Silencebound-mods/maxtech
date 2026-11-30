package dev.silencebound.maxtech.farms.vat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import org.junit.jupiter.api.Test;

/** The gel vat's kinds stack as the owner decided (2026-11-30), with the preset values per tier. */
class VatUpgradesTest {
    @Test
    void speedStacksByBonusAbove100() {
        assertEquals(100, VatUpgrades.SPEED.totalOf(), "no upgrades");
        assertEquals(250, VatUpgrades.SPEED.totalOf(250), "one speed II");
        assertEquals(400, VatUpgrades.SPEED.totalOf(250, 250), "two speed II");
        // 100 + 50 + 400 + 1900.
        assertEquals(2450, VatUpgrades.SPEED.totalOf(150, 500, 2000));
    }

    @Test
    void batchKillsAddUpToTheCap() {
        assertEquals(1, VatUpgrades.BATCH.totalOf(), "no upgrades");
        assertEquals(8, VatUpgrades.BATCH.totalOf(4, 4), "batch x4 + x4");
        assertEquals(26, VatUpgrades.BATCH.totalOf(2, 8, 16));
        assertEquals(64, VatUpgrades.BATCH.totalOf(16, 16, 16, 16), "four batch IV");
        assertEquals(CycleNumbers.MAX_KILLS, VatUpgrades.BATCH.totalOf(1000, 1000, 1000, 1000), "kills are capped");
    }

    @Test
    void playerKillCardsAddUpToTheCap() {
        assertEquals(0, VatUpgrades.PLAYER_KILL.totalOf(), "no card");
        assertEquals(2, VatUpgrades.PLAYER_KILL.totalOf(2));
        assertEquals(8, VatUpgrades.PLAYER_KILL.totalOf(2, 2, 2, 2), "four cards add their bonus");
        assertEquals(CycleNumbers.PLAYER_KILL_CAP, VatUpgrades.PLAYER_KILL.totalOf(5, 5, 5), "capped");
        assertEquals(10, CycleNumbers.PLAYER_KILL_CAP);
    }

    @Test
    void factorText() {
        assertEquals("2.5", VatUpgrades.factorText(250));
        assertEquals("10", VatUpgrades.factorText(1000));
    }
}
