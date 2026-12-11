package dev.silencebound.maxtech.lib.testing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.Direction;

/**
 * Finds z-fighting in test geometry: two faces that lie in one plane, overlap with a positive area and look different
 * (different keys: texture, sprite or colour). They must face the same way, unless one of them is drawn from both sides
 * ({@link Face#twoSided()}, a no-cull render type). Faces with the same key draw the same pixels, so their overlap is
 * ignored; faces that only touch along an edge never fight. A deliberate overlap is marked with an {@link Allow} for
 * one model or renderer and a one-line reason; an allow that matches nothing fails, so none goes stale.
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
     * looks like; {@code twoSided} is true when it is drawn without backface culling.
     */
    public record Face(String where, Direction facing, double depth, double minU, double minV, double maxU, double maxV,
            String key, boolean twoSided) {

        /** The one-sided face of the box {@code min..max} on its {@code facing} side. */
        public static Face ofBox(String where, Direction facing, double minX, double minY, double minZ, double maxX,
                double maxY, double maxZ, String key) {
            return ofBox(where, facing, minX, minY, minZ, maxX, maxY, maxZ, key, false);
        }

        /** The face of the box {@code min..max} on its {@code facing} side. */
        public static Face ofBox(String where, Direction facing, double minX, double minY, double minZ, double maxX,
                double maxY, double maxZ, String key, boolean twoSided) {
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
                    Math.max(min[u], max[u]), Math.max(min[v], max[v]), key, twoSided);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "[%s %s, key %s%s] (%.4f, %.4f)-(%.4f, %.4f)", where, facing.getName(),
                    key, twoSided ? ", two-sided" : "", minU, minV, maxU, maxV);
        }
    }

    /** Two faces that would z-fight. */
    public record Overlap(Face a, Face b) {
        /** The shared plane, as {@code "plane z=0.2500"}. */
        public String plane() {
            return String.format(Locale.ROOT, "plane %s=%.4f", a.facing().getAxis().getName(), a.depth());
        }

        @Override
        public String toString() {
            return plane() + ": " + a + " and " + b;
        }
    }

    /**
     * A deliberate overlap in the model or renderer {@code scope} (the {@code what} of
     * {@link #assertNoOverlaps(String, List, double, Allow...)}; a model's id for {@link ModelFaces}), matched by both
     * faces' {@code where} labels or by both keys, in either order.
     */
    public record Allow(String scope, String reason, String first, String second, boolean byKey) {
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

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "allow%s(%s: %s, %s; %s)", byKey ? "Keys" : "", scope, first, second,
                    reason);
        }
    }

    /**
     * Allows the overlap of the faces labelled {@code whereA} and {@code whereB} in {@code scope}, for {@code reason}.
     */
    public static Allow allow(String scope, String whereA, String whereB, String reason) {
        return new Allow(scope, reason, whereA, whereB, false);
    }

    /** Allows every overlap between faces keyed {@code keyA} and {@code keyB} in {@code scope}, for {@code reason}. */
    public static Allow allowKeys(String scope, String keyA, String keyB, String reason) {
        return new Allow(scope, reason, keyA, keyB, true);
    }

    /** Every pair of faces that would z-fight, in list order. */
    public static List<Overlap> overlaps(List<Face> faces, double epsilon) {
        return overlaps(faces, epsilon, List.of(), new HashSet<>());
    }

    /** Every pair of faces that would z-fight and no allow matches; the allows that matched go into {@code used}. */
    public static List<Overlap> overlaps(List<Face> faces, double epsilon, List<Allow> allowed, Set<Allow> used) {
        List<Overlap> found = new ArrayList<>();
        for (int i = 0; i < faces.size(); i++) {
            for (int j = i + 1; j < faces.size(); j++) {
                Face a = faces.get(i);
                Face b = faces.get(j);
                if (fight(a, b, epsilon)) {
                    Overlap overlap = new Overlap(a, b);
                    boolean allowedHere = false;
                    for (Allow allow : allowed) {
                        if (allow.matches(overlap)) {
                            used.add(allow);
                            allowedHere = true;
                        }
                    }
                    if (!allowedHere) {
                        found.add(overlap);
                    }
                }
            }
        }
        return found;
    }

    /**
     * Whether two faces share a plane, overlap with a positive area and have different keys, and either face the same
     * way or one of them is two-sided.
     */
    public static boolean fight(Face a, Face b, double epsilon) {
        if (a.facing().getAxis() != b.facing().getAxis() || a.key().equals(b.key())
                || Math.abs(a.depth() - b.depth()) > epsilon) {
            return false;
        }
        if (a.facing() != b.facing() && !a.twoSided() && !b.twoSided()) {
            return false;
        }
        double u = Math.min(a.maxU(), b.maxU()) - Math.max(a.minU(), b.minU());
        double v = Math.min(a.maxV(), b.maxV()) - Math.max(a.minV(), b.minV());
        return u > epsilon && v > epsilon;
    }

    /**
     * Fails with every unallowed overlap in {@code faces}, one per line, and with every allow that is not for
     * {@code what} (the model or renderer's name) or matches nothing.
     *
     * @throws AssertionError
     *             when two faces would z-fight or an allow is stale
     */
    public static void assertNoOverlaps(String what, List<Face> faces, double epsilon, Allow... allowed) {
        Set<Allow> used = new HashSet<>();
        List<String> problems = problems(what, faces, epsilon, List.of(allowed), used);
        for (Allow allow : allowed) {
            if (!used.contains(allow)) {
                problems.add(stale(allow));
            }
        }
        if (!problems.isEmpty()) {
            throw new AssertionError(String.join("\n", problems));
        }
    }

    /** The overlaps in {@code faces} as failure lines, with only the allows scoped to {@code what}. */
    static List<String> problems(String what, List<Face> faces, double epsilon, List<Allow> allowed, Set<Allow> used) {
        List<Allow> scoped = new ArrayList<>();
        for (Allow allow : allowed) {
            if (allow.scope().equals(what)) {
                scoped.add(allow);
            }
        }
        List<Overlap> found = overlaps(faces, epsilon, scoped, used);
        List<String> problems = new ArrayList<>();
        if (!found.isEmpty()) {
            StringBuilder message = new StringBuilder(what).append(": ").append(found.size())
                    .append(" overlapping faces would z-fight");
            for (Overlap overlap : found) {
                message.append("\n  ").append(overlap);
            }
            problems.add(message.toString());
        }
        return problems;
    }

    static String stale(Allow allow) {
        return "Stale " + allow + ": it matches no overlap in " + allow.scope();
    }
}
