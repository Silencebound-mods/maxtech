package dev.silencebound.maxtech.farms.lab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.specimen.DangerClass;
import org.junit.jupiter.api.Test;

/** The success curve (PRD 9): 25/50/75 % at generations 1/5/10, monotonic, shifted per class and capped. */
class SuccessCurveTest {
    private static final SuccessCurve DEFAULT = SuccessCurve.parse("1=25, 5=50, 10=75").orElseThrow();

    @Test
    void defaultPoints() {
        assertEquals(2500, DEFAULT.chance(1, DangerClass.I, 0, 90));
        assertEquals(5000, DEFAULT.chance(5, DangerClass.I, 0, 90));
        assertEquals(7500, DEFAULT.chance(10, DangerClass.I, 0, 90));
    }

    @Test
    void linearBetweenAndFlatOutside() {
        assertEquals(3125, DEFAULT.basisPoints(2));
        assertEquals(5500, DEFAULT.basisPoints(6));
        assertEquals(2500, DEFAULT.basisPoints(0));
        assertEquals(7500, DEFAULT.basisPoints(12));
    }

    @Test
    void monotonicInGeneration() {
        for (DangerClass danger : DangerClass.values()) {
            int start = 25 - 5 * (danger.level() - 1);
            int last = -1;
            for (int generation = 1; generation <= 10; generation++) {
                int chance = DEFAULT.chance(generation, danger, start, 90);
                assertTrue(chance >= last, danger + " at " + generation);
                last = chance;
            }
        }
    }

    @Test
    void higherClassesStartLower() {
        // Default starts: 25, 20, 15, 10, 5; the curve shifts by the same amount.
        assertEquals(2000, DEFAULT.chance(1, DangerClass.II, 20, 90));
        assertEquals(500, DEFAULT.chance(1, DangerClass.V, 5, 90));
        assertEquals(5500, DEFAULT.chance(10, DangerClass.V, 5, 90));
        // Class I ignores the start; it is the curve's first point.
        assertEquals(2500, DEFAULT.chance(1, DangerClass.I, 0, 90));
    }

    @Test
    void cappedAndNeverBelowZero() {
        SuccessCurve high = SuccessCurve.parse("1=50, 10=100").orElseThrow();
        assertEquals(9000, high.chance(10, DangerClass.I, 0, 90));
        assertEquals(SuccessCurve.CERTAIN, high.chance(10, DangerClass.I, 0, 100));
        assertEquals(0, DEFAULT.chance(1, DangerClass.V, 0, 90));
        assertEquals(0, DEFAULT.chance(10, DangerClass.I, 0, 0));
    }

    @Test
    void parsesTablesInAnyOrder() {
        SuccessCurve curve = SuccessCurve.parse("10=75,1=25 , 5 = 50").orElseThrow();
        assertEquals(5000, curve.basisPoints(5));
        assertEquals(4000, SuccessCurve.parse("3=40").orElseThrow().basisPoints(9));
    }

    @Test
    void refusesWhatIsNotATable() {
        assertFalse(SuccessCurve.isValid(""));
        assertFalse(SuccessCurve.isValid("1=25,"));
        assertFalse(SuccessCurve.isValid("1:25"));
        assertFalse(SuccessCurve.isValid("1=25,1=30"));
        assertFalse(SuccessCurve.isValid("0=25"));
        assertFalse(SuccessCurve.isValid("1=101"));
        assertFalse(SuccessCurve.isValid("a=b"));
        assertTrue(SuccessCurve.isValid("1=0"));
    }
}
