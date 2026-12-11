package dev.silencebound.maxtech.lib.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class FacesTest {
    private static final double EPSILON = 1.0E-6;

    private static Faces.Face north(String where, double minX, double minY, double maxX, double maxY, String key) {
        return Faces.Face.ofBox(where, Direction.NORTH, minX, minY, 0.25, maxX, maxY, 0.75, key);
    }

    @Test
    void overlappingFacesWithDifferentKeysFight() {
        List<Faces.Face> faces = List.of(north("a", 0, 0, 0.5, 0.5, "stone"), north("b", 0.25, 0.25, 1, 1, "dirt"));
        List<Faces.Overlap> found = Faces.overlaps(faces, EPSILON);
        assertEquals(1, found.size());
        assertEquals("plane z=0.2500", found.get(0).plane());
        AssertionError error = assertThrows(AssertionError.class,
                () -> Faces.assertNoOverlaps("model test", faces, EPSILON));
        String message = String.valueOf(error.getMessage());
        assertTrue(message.contains("model test"), message);
        assertTrue(message.contains("[a north, key stone]") && message.contains("[b north, key dirt]"), message);
    }

    @Test
    void sameKeyOppositeFacingAndTouchingEdgesPass() {
        Faces.Face face = north("a", 0, 0, 0.5, 0.5, "stone");
        Faces.Face sameKey = north("b", 0.25, 0.25, 1, 1, "stone");
        // The south face of a box whose max z is 0.25 lies in the same plane but faces the other way.
        Faces.Face opposite = Faces.Face.ofBox("c", Direction.SOUTH, 0, 0, 0, 1, 1, 0.25, "dirt");
        Faces.Face touching = north("d", 0.5, 0, 1, 0.5, "dirt");
        Faces.Face otherPlane = Faces.Face.ofBox("e", Direction.NORTH, 0, 0, 0.5, 1, 1, 1, "dirt");
        for (Faces.Face other : List.of(sameKey, opposite, touching, otherPlane)) {
            Faces.assertNoOverlaps("test", List.of(face, other), EPSILON);
        }
    }

    @Test
    void aTwoSidedFaceFightsTheOppositeFacing() {
        Faces.Face face = north("a", 0, 0, 1, 1, "stone");
        Faces.Face glass = Faces.Face.ofBox("glass", Direction.SOUTH, 0, 0, 0, 1, 1, 0.25, "glass", true);
        assertEquals(1, Faces.overlaps(List.of(face, glass), EPSILON).size());
        assertEquals(1, Faces.overlaps(List.of(glass, face), EPSILON).size());
    }

    @Test
    void epsilonBoundaries() {
        double epsilon = 1.0E-3;
        Faces.Face face = north("a", 0, 0, 1, 1, "stone");
        // Overlap width just inside epsilon is touching; just past it is a fight.
        assertFalse(Faces.fight(face, north("b", 1 - 0.5E-3, 0, 2, 1, "dirt"), epsilon));
        assertTrue(Faces.fight(face, north("b", 1 - 2E-3, 0, 2, 1, "dirt"), epsilon));
        // Depth apart just inside epsilon is one plane; just past it two.
        Faces.Face near = Faces.Face.ofBox("c", Direction.NORTH, 0, 0, 0.25 + 0.5E-3, 1, 1, 1, "dirt");
        Faces.Face far = Faces.Face.ofBox("c", Direction.NORTH, 0, 0, 0.25 + 2E-3, 1, 1, 1, "dirt");
        assertTrue(Faces.fight(face, near, epsilon));
        assertFalse(Faces.fight(face, far, epsilon));
    }

    @Test
    void allowedPairsPass() {
        Faces.Face a = north("a", 0, 0, 1, 1, "stone");
        Faces.Face b = north("b", 0, 0, 1, 1, "dirt");
        Faces.Face c = north("c", 0, 0, 1, 1, "glass");
        Faces.assertNoOverlaps("test", List.of(a, b), EPSILON, Faces.allow("test", "b", "a", "decal over the body"));
        Faces.assertNoOverlaps("test", List.of(a, b, c), EPSILON,
                Faces.allowKeys("test", "stone", "dirt", "decal over the body"),
                Faces.allowKeys("test", "glass", "stone", "glass shell"), Faces.allow("test", "c", "b", "glass shell"));
        // An allow covers only its own pair.
        assertEquals(1, Faces.overlaps(List.of(a, b, c), EPSILON,
                List.of(Faces.allow("test", "a", "b", "decal"), Faces.allowKeys("test", "glass", "stone", "glass")),
                new HashSet<>()).size());
        assertThrows(IllegalArgumentException.class, () -> Faces.allow("test", "a", "b", " "));
    }

    @Test
    void anAllowForAnotherScopeOrMatchingNothingFails() {
        Faces.Face a = north("a", 0, 0, 1, 1, "stone");
        Faces.Face b = north("b", 0, 0, 1, 1, "dirt");
        AssertionError otherScope = assertThrows(AssertionError.class,
                () -> Faces.assertNoOverlaps("test", List.of(a, b), EPSILON, Faces.allow("other", "a", "b", "decal")));
        String message = String.valueOf(otherScope.getMessage());
        assertTrue(message.contains("test: 1 overlapping") && message.contains("Stale allow(other: a, b"), message);
        AssertionError stale = assertThrows(AssertionError.class,
                () -> Faces.assertNoOverlaps("test", List.of(a), EPSILON, Faces.allowKeys("test", "x", "y", "gone")));
        assertTrue(String.valueOf(stale.getMessage()).contains("Stale allowKeys(test: x, y; gone)"),
                stale.getMessage());
    }

    @Test
    void ofBoxPicksTheSideAndTheOtherAxes() {
        Faces.Face up = Faces.Face.ofBox("up", Direction.UP, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, "k");
        assertEquals(0.5, up.depth());
        assertEquals(List.of(0.1, 0.3, 0.4, 0.6), List.of(up.minU(), up.minV(), up.maxU(), up.maxV()));
        Faces.Face west = Faces.Face.ofBox("west", Direction.WEST, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, "k");
        assertEquals(0.1, west.depth());
        assertEquals(List.of(0.2, 0.3, 0.5, 0.6), List.of(west.minU(), west.minV(), west.maxU(), west.maxV()));
    }
}
