package dev.silencebound.maxtech.lib.testing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.Direction;

/**
 * Finds z-fighting in test geometry: two faces that lie in one plane, face the same way, overlap with a positive area
 * and look different (different keys: texture, sprite or colour). Faces with the same key draw the same pixels, so
 * their overlap is ignored; faces that only touch along an edge, or face opposite ways, never fight. A deliberate
 * overlap is marked with an {@link Allow} and a one-line reason.
 *
 * <p>
 * Test fixture for every mod's model and renderer tests ({@link ModelFaces}, Lib neoforge's {@code RecordingBuffers});
 * not api. Plain data, single-threaded.
 */
public final class Faces {
    private Faces() {
    }

    /**
     * One axis-aligned face. {@code depth} is the plane's coordinate on the facing's axis; the rectangle spans
     * {@code [minU, maxU] x [minV, maxV]} on the other two axes in x, y, z order (x faces: y and z; y faces: x and z; z
     * faces: x and y). {@code where} names the face in failure messages ("element 2 north"); {@code key} is what it
     * looks like.
     */
    public record Face(String where, Direction facing, double depth, double minU, double minV, double maxU, double maxV,
            String key) {

        /** The face of the box {@code min..max} on its {@code facing} side. */
        public static Face ofBox(String where, Direction facing, double minX, double minY, double minZ, double maxX,
                double maxY, double maxZ, String key) {
            double[] min = {minX, minY, minZ};
            double[] max = {maxX, maxY, maxZ};
            int axis = switch (facing.getAxis()) {
                case X -> 0;
                case Y -> 1;
                case Z -> 2;
            };
            int u = axis == 0 ? 1 : 0;
            int v = axis == 2 ? 1 : 2;
            double depth = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? max[axis] : min[axis];
            return new Face(where, facing, depth, Math.min(min[u], max[u]), Math.min(min[v], max[v]),
                    Math.max(min[u], max[u]), Math.max(min[v], max[v]), key);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "[%s, key %s] (%.4f, %.4f)-(%.4f, %.4f)", where, key, minU, minV, maxU,
                    maxV);
        }
    }

    /** Two faces that would z-fight. */
    public record Overlap(Face a, Face b) {
        /** The shared plane, as {@code "north plane z=0.2500"}. */
        public String plane() {
            Direction.Axis axis = a.facing().getAxis();
            return String.format(Locale.ROOT, "%s plane %s=%.4f", a.facing().getName(), axis.getName(), a.depth());
        }

        @Override
        public String toString() {
            return plane() + ": " + a + " and " + b;
        }
    }

    /** A deliberate overlap, matched by both faces' {@code where} labels or by both keys (either order). */
    public record Allow(String reason, String first, String second, boolean byKey) {
        public Allow {
            if (reason.isBlank()) {
                throw new IllegalArgumentException("An allowed overlap needs a reason");
            }
        }

        boolean matches(Overlap overlap) {
            String a = byKey ? overlap.a().key() : overlap.a().where();
            String b = byKey ? overlap.b().key() : overlap.b().where();
            return (a.equals(first) && b.equals(second)) || (a.equals(second) && b.equals(first));
        }
    }

    /** Allows the overlap of the faces labelled {@code whereA} and {@code whereB}, for {@code reason}. */
    public static Allow allow(String whereA, String whereB, String reason) {
        return new Allow(reason, whereA, whereB, false);
    }

    /** Allows every overlap between faces keyed {@code keyA} and {@code keyB}, for {@code reason}. */
    public static Allow allowKeys(String keyA, String keyB, String reason) {
        return new Allow(reason, keyA, keyB, true);
    }

    /** Every pair of faces that would z-fight, in list order. */
    public static List<Overlap> overlaps(List<Face> faces, double epsilon) {
        return overlaps(faces, epsilon, List.of());
    }

    /** Every pair of faces that would z-fight and is not allowed, in list order. */
    public static List<Overlap> overlaps(List<Face> faces, double epsilon, List<Allow> allowed) {
        List<Overlap> found = new ArrayList<>();
        for (int i = 0; i < faces.size(); i++) {
            for (int j = i + 1; j < faces.size(); j++) {
                Face a = faces.get(i);
                Face b = faces.get(j);
                if (fight(a, b, epsilon)) {
                    Overlap overlap = new Overlap(a, b);
                    if (!isAllowed(overlap, allowed)) {
                        found.add(overlap);
                    }
                }
            }
        }
        return found;
    }

    /** Whether two faces share a plane and a facing, overlap with a positive area and have different keys. */
    public static boolean fight(Face a, Face b, double epsilon) {
        if (a.facing() != b.facing() || a.key().equals(b.key()) || Math.abs(a.depth() - b.depth()) > epsilon) {
            return false;
        }
        double u = Math.min(a.maxU(), b.maxU()) - Math.max(a.minU(), b.minU());
        double v = Math.min(a.maxV(), b.maxV()) - Math.max(a.minV(), b.minV());
        return u > epsilon && v > epsilon;
    }

    /**
     * Fails with every unallowed overlap in {@code faces}, one per line; {@code what} names the model or renderer.
     *
     * @throws AssertionError
     *             when two faces would z-fight
     */
    public static void assertNoOverlaps(String what, List<Face> faces, double epsilon, Allow... allowed) {
        List<Overlap> found = overlaps(faces, epsilon, List.of(allowed));
        if (!found.isEmpty()) {
            StringBuilder message = new StringBuilder(what).append(": ").append(found.size())
                    .append(" overlapping faces would z-fight");
            for (Overlap overlap : found) {
                message.append("\n  ").append(overlap);
            }
            throw new AssertionError(message.toString());
        }
    }

    private static boolean isAllowed(Overlap overlap, List<Allow> allowed) {
        for (Allow allow : allowed) {
            if (allow.matches(overlap)) {
                return true;
            }
        }
        return false;
    }
}
