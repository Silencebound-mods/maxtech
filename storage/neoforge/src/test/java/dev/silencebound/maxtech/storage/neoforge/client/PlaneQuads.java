package dev.silencebound.maxtech.storage.neoforge.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/**
 * Records quads of any shape that lie in planes of constant z (a screen picture drawn facing north or south, or a
 * hologram's panel before Lib turns it) and finds pairs that z-fight: same plane, another colour, and an overlap with a
 * positive area, by separating axes. Lib's {@code RecordingBuffers} only keeps axis-aligned rectangles; graph lines,
 * arcs and triangles are turned or sloped quads. Test only, single-threaded.
 */
final class PlaneQuads implements MultiBufferSource {
    private static final double EPSILON = 1.0E-6;
    private static final double AREA = 1.0E-5;

    /** One quad: its corners in x and y, its z and colour. */
    static final class Quad {
        private final int index;
        private final double[] xs;
        private final double[] ys;
        private final double z;
        private final int argb;

        Quad(int index, double[] xs, double[] ys, double z, int argb) {
            this.index = index;
            this.xs = xs;
            this.ys = ys;
            this.z = z;
            this.argb = argb;
        }

        double[] xs() {
            return xs;
        }

        double[] ys() {
            return ys;
        }

        double z() {
            return z;
        }

        int argb() {
            return argb;
        }

        @Override
        public String toString() {
            StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "quad %d #%08x z=%.4f", index, argb, z));
            for (int i = 0; i < xs.length; i++) {
                out.append(String.format(Locale.ROOT, " (%.3f, %.3f)", xs[i], ys[i]));
            }
            return out.toString();
        }
    }

    private final List<float[]> vertices = new ArrayList<>();
    private final List<Integer> colours = new ArrayList<>();
    private int skipped;

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        boolean quads = type.mode() == VertexFormat.Mode.QUADS;
        return new VertexConsumer() {
            @Override
            public VertexConsumer addVertex(float x, float y, float z) {
                if (quads) {
                    vertices.add(new float[]{x, y, z});
                    colours.add(0xFFFFFFFF);
                }
                return this;
            }

            @Override
            public VertexConsumer setColor(int red, int green, int blue, int alpha) {
                if (quads) {
                    colours.set(colours.size() - 1,
                            (alpha & 0xFF) << 24 | (red & 0xFF) << 16 | (green & 0xFF) << 8 | (blue & 0xFF));
                }
                return this;
            }

            @Override
            public VertexConsumer setUv(float u, float v) {
                return this;
            }

            @Override
            public VertexConsumer setUv1(int u, int v) {
                return this;
            }

            @Override
            public VertexConsumer setUv2(int u, int v) {
                return this;
            }

            @Override
            public VertexConsumer setNormal(float x, float y, float z) {
                return this;
            }
        };
    }

    /** Every recorded quad flat in z; the others count in {@link #skipped()}. */
    List<Quad> quads() {
        List<Quad> out = new ArrayList<>();
        skipped = 0;
        for (int q = 0; q + 4 <= vertices.size(); q += 4) {
            double z = vertices.get(q)[2];
            List<double[]> corners = new ArrayList<>();
            boolean flat = true;
            for (int v = 0; v < 4; v++) {
                float[] p = vertices.get(q + v);
                flat &= Math.abs(p[2] - z) <= EPSILON;
                boolean repeated = false;
                for (double[] c : corners) {
                    repeated |= Math.abs(c[0] - p[0]) <= EPSILON && Math.abs(c[1] - p[1]) <= EPSILON;
                }
                if (!repeated) {
                    corners.add(new double[]{p[0], p[1]});
                }
            }
            if (!flat) {
                skipped++;
                continue;
            }
            if (corners.size() < 3) {
                continue;
            }
            double[] xs = new double[corners.size()];
            double[] ys = new double[corners.size()];
            for (int i = 0; i < corners.size(); i++) {
                xs[i] = corners.get(i)[0];
                ys[i] = corners.get(i)[1];
            }
            out.add(new Quad(q / 4, xs, ys, z, colours.get(q)));
        }
        return out;
    }

    /** Quads that were not flat in z. */
    int skipped() {
        return skipped;
    }

    /** Every pair of quads in one plane, of different colours, that overlap with a positive area. */
    List<String> overlaps() {
        List<Quad> quads = quads();
        List<String> found = new ArrayList<>();
        for (int i = 0; i < quads.size(); i++) {
            for (int j = i + 1; j < quads.size(); j++) {
                Quad a = quads.get(i);
                Quad b = quads.get(j);
                if (a.argb() != b.argb() && Math.abs(a.z() - b.z()) <= EPSILON && overlap(a, b)) {
                    found.add(a + " and " + b);
                }
            }
        }
        return found;
    }

    /** Convex polygons overlap with a positive area when no edge normal of either separates them. */
    private static boolean overlap(Quad a, Quad b) {
        return !separated(a, a, b) && !separated(b, a, b);
    }

    private static boolean separated(Quad edges, Quad a, Quad b) {
        int n = edges.xs().length;
        for (int i = 0; i < n; i++) {
            double ex = edges.xs()[(i + 1) % n] - edges.xs()[i];
            double ey = edges.ys()[(i + 1) % n] - edges.ys()[i];
            double length = Math.hypot(ex, ey);
            if (length <= EPSILON) {
                continue;
            }
            double nx = -ey / length;
            double ny = ex / length;
            double[] ra = range(a, nx, ny);
            double[] rb = range(b, nx, ny);
            if (Math.min(ra[1], rb[1]) - Math.max(ra[0], rb[0]) <= Math.sqrt(AREA)) {
                return true;
            }
        }
        return false;
    }

    private static double[] range(Quad quad, double nx, double ny) {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (int i = 0; i < quad.xs().length; i++) {
            double d = quad.xs()[i] * nx + quad.ys()[i] * ny;
            min = Math.min(min, d);
            max = Math.max(max, d);
        }
        return new double[]{min, max};
    }
}
