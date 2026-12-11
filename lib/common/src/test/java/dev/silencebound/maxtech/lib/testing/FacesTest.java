package dev.silencebound.maxtech.lib.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        assertEquals("north plane z=0.2500", found.get(0).plane());
        AssertionError error = assertThrows(AssertionError.class,
                () -> Faces.assertNoOverlaps("model test", faces, EPSILON));
        String message = String.valueOf(error.getMessage());
        assertTrue(message.contains("model test"), message);
        assertTrue(message.contains("[a, key stone]") && message.contains("[b, key dirt]"), message);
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
    void allowedPairsPass() {
        Faces.Face a = north("a", 0, 0, 1, 1, "stone");
        Faces.Face b = north("b", 0, 0, 1, 1, "dirt");
        Faces.Face c = north("c", 0, 0, 1, 1, "glass");
        Faces.assertNoOverlaps("test", List.of(a, b), EPSILON, Faces.allow("b", "a", "decal over the body"));
        Faces.assertNoOverlaps("test", List.of(a, b, c), EPSILON,
                Faces.allowKeys("stone", "dirt", "decal over the body"),
                Faces.allowKeys("glass", "stone", "glass shell"), Faces.allow("c", "b", "glass shell"));
        // An allow covers only its own pair.
        assertEquals(1,
                Faces.overlaps(List.of(a, b, c), EPSILON,
                        List.of(Faces.allow("a", "b", "decal"), Faces.allowKeys("glass", "stone", "glass shell")))
                        .size());
        assertThrows(IllegalArgumentException.class, () -> Faces.allow("a", "b", " "));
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
