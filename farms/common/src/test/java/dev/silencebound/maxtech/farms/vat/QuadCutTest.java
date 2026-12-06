package dev.silencebound.maxtech.farms.vat;

import static dev.silencebound.maxtech.farms.vat.QuadCut.STRIDE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The scan line's cut of a quad (FM3 item 12). */
class QuadCutTest {
    private final float[] out = new float[QuadCut.MAX_VERTICES * STRIDE];
    private final int[] source = new int[QuadCut.MAX_VERTICES];

    /** A quad from (x, y, u, v) corners, normal along z, red 100 times the corner's index. */
    private static float[] quad(float... corners) {
        float[] q = new float[4 * STRIDE];
        for (int i = 0; i < 4; i++) {
            q[i * STRIDE + QuadCut.X] = corners[i * 4];
            q[i * STRIDE + QuadCut.Y] = corners[i * 4 + 1];
            q[i * STRIDE + QuadCut.U] = corners[i * 4 + 2];
            q[i * STRIDE + QuadCut.V] = corners[i * 4 + 3];
            q[i * STRIDE + QuadCut.NZ] = 1F;
            q[i * STRIDE + QuadCut.R] = i * 100F;
        }
        return q;
    }

    private float at(int vertex, int field) {
        return out[vertex * STRIDE + field];
    }

    /** A wall from y 0 to 1 whose v runs 1 (bottom) to 0 (top). */
    private static float[] wall() {
        return quad(0, 0, 0, 1, 1, 0, 1, 1, 1, 1, 1, 0, 0, 1, 0, 0);
    }

    @Test
    void aQuadWhollyBelowPassesUnchanged() {
        float[] in = wall();
        assertEquals(4, QuadCut.cut(in, 1F, out, source));
        for (int i = 0; i < 4 * STRIDE; i++) {
            assertEquals(in[i], out[i]);
        }
    }

    @Test
    void aQuadWhollyAboveIsDropped() {
        assertEquals(0, QuadCut.cut(wall(), -0.01F, out, source));
    }

    @Test
    void aCrossingQuadKeepsTheLowerPartWithInterpolatedUv() {
        assertEquals(4, QuadCut.cut(wall(), 0.25F, out, source));
        assertEquals(0.25F, at(2, QuadCut.Y), 1e-6F);
        assertEquals(0.25F, at(3, QuadCut.Y), 1e-6F);
        // v runs from 1 at the bottom to 0 at the top: a quarter up is 0.75.
        assertEquals(0.75F, at(2, QuadCut.V), 1e-6F);
        assertEquals(0.75F, at(3, QuadCut.V), 1e-6F);
        assertEquals(1F, at(2, QuadCut.U), 1e-6F);
        assertEquals(0F, at(3, QuadCut.U), 1e-6F);
        assertEquals(1F, at(2, QuadCut.NZ), 1e-6F);
        // The cut vertex between corner 1 (red 100) and corner 2 (red 200) lies a quarter along.
        assertEquals(125F, at(2, QuadCut.R), 1e-4F);
        assertEquals(1, source[2]);
        assertEquals(0, source[3]);
    }

    @Test
    void aTiltedQuadBecomesAPentagonOrATriangle() {
        // A diamond with corners at heights 0, 1, 2, 1.
        float[] diamond = quad(0, 0, 0, 0, 1, 1, 1, 0, 0, 2, 1, 1, -1, 1, 0, 1);
        assertEquals(5, QuadCut.cut(diamond, 1.5F, out, source));
        assertEquals(3, QuadCut.cut(diamond, 0.5F, out, source));
        for (int i = 0; i < 3; i++) {
            assertTrue(at(i, QuadCut.Y) <= 0.5F + 1e-6F);
        }
    }

    @Test
    void theLineSnapsDownToWholeStepsAboveTheOrigin() {
        float step = 1F / 16F;
        assertEquals(1F + 3 * step, QuadCut.snap(1F + 3.9F * step, 1F, step), 1e-6F);
        assertEquals(1F + 3 * step, QuadCut.snap(1F + 3 * step, 1F, step), 1e-6F);
        assertEquals(1F, QuadCut.snap(0.5F, 1F, step), 0F);
        assertEquals(0F, QuadCut.snap(0.03F, 0F, step), 1e-6F);
    }
}
