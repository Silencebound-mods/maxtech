package dev.silencebound.maxtech.farms.specimen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The danger score (PRD 5.4) and its cuts into classes I to V. */
class DangerClassTest {
    /** The default cuts: class II from 40, III from 100, IV from 200, V from 400. */
    private static DangerClass ofScore(double score) {
        return DangerClass.ofScore(score, 40, 100, 200, 400);
    }

    @Test
    void scoreWeighsAttackAndArmour() {
        // A zombie: 20 health, 3 attack, 2 armour.
        assertEquals(32, DangerClass.score(20, 3, 2));
        assertEquals(130, DangerClass.score(100, 15, 0));
        assertEquals(560, DangerClass.score(500, 30, 0));
    }

    @Test
    void missingStatsCountAsZero() {
        // A modded mob without attributes scores 0 and is class I; a cow has no attack.
        assertEquals(0, DangerClass.score(0, 0, 0));
        assertEquals(10, DangerClass.score(10, 0, 0));
        assertEquals(10, DangerClass.score(10, -4, -1));
        assertEquals(DangerClass.I, ofScore(0));
    }

    @Test
    void cutsAreTheLowestScoreOfEachClass() {
        assertEquals(DangerClass.I, ofScore(39.9));
        assertEquals(DangerClass.II, ofScore(40));
        assertEquals(DangerClass.II, ofScore(99));
        assertEquals(DangerClass.III, ofScore(100));
        assertEquals(DangerClass.IV, ofScore(200));
        assertEquals(DangerClass.IV, ofScore(399));
        assertEquals(DangerClass.V, ofScore(400));
        assertEquals(DangerClass.V, ofScore(1_000_000));
    }

    @Test
    void cutsOutOfOrderLetTheHigherClassWin() {
        // Class V from 50 but class III from 100: a score of 120 is class V.
        assertEquals(DangerClass.V, DangerClass.ofScore(120, 40, 100, 200, 50));
        assertEquals(DangerClass.II, DangerClass.ofScore(45, 40, 100, 200, 50));
    }

    @Test
    void levelsAndNames() {
        assertEquals(1, DangerClass.I.level());
        assertEquals(5, DangerClass.V.level());
        assertEquals(DangerClass.III, DangerClass.ofLevel(3));
        assertEquals(DangerClass.V, DangerClass.ofLevel(9));
        assertEquals(DangerClass.I, DangerClass.ofLevel(0));
        assertTrue(DangerClass.III.isAbove(DangerClass.II));
        assertFalse(DangerClass.II.isAbove(DangerClass.II));
        assertEquals("specimen.maxtech_farms.danger_class.iv", DangerClass.IV.translationKey());
    }
}
