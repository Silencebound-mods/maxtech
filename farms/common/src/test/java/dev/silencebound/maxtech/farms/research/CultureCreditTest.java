package dev.silencebound.maxtech.farms.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.specimen.DangerClass;
import org.junit.jupiter.api.Test;

/** The points of a successful cycle and the milestone targets (Farms PRD 6, "learning by running"). */
class CultureCreditTest {
    @Test
    void pointsScaleWithTheDangerClass() {
        assertEquals(1, CultureCredit.points(1, DangerClass.I, false, 45));
        assertEquals(3, CultureCredit.points(1, DangerClass.III, false, 45));
        assertEquals(25, CultureCredit.points(5, DangerClass.V, false, 45));
        assertEquals(0, CultureCredit.points(0, DangerClass.V, false, 0));
    }

    @Test
    void theBonusComesOnlyWithTheFirstCulture() {
        assertEquals(47, CultureCredit.points(1, DangerClass.II, true, 45));
        assertEquals(2, CultureCredit.points(1, DangerClass.II, false, 45));
    }

    @Test
    void mineralPointsScaleWithTheMediumTier() {
        assertEquals(3, CultureCredit.mineralPoints(1, 3, false, 180));
        assertEquals(182, CultureCredit.mineralPoints(1, 2, true, 180));
        assertEquals(0, CultureCredit.mineralPoints(0, 3, false, 0));
    }

    @Test
    void aMilestoneNeedsBothTargets() {
        MilestoneOption option = new MilestoneOption(200, 4);
        assertTrue(option.met(200, 4, 1.0));
        assertTrue(option.met(5000, 9, 1.0));
        assertFalse(option.met(199, 9, 1.0), "too few cycles");
        assertFalse(option.met(5000, 3, 1.0), "too few mobs");
    }

    @Test
    void milestoneTargetsFollowTheCostMultiplier() {
        MilestoneOption option = new MilestoneOption(200, 4);
        assertFalse(option.met(200, 4, 2.0));
        assertTrue(option.met(400, 8, 2.0));
        assertTrue(option.met(100, 2, 0.5));
        assertTrue(option.met(2, 1, 0.01), "rounded up, at least one mob");
        assertFalse(option.met(1, 1, 0.01));
        assertFalse(option.met(2, 0, 0.01));
    }
}
