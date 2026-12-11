package dev.silencebound.maxtech.lib.neoforge.testing;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.silencebound.maxtech.lib.testing.Faces;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * A {@link MultiBufferSource} that records what a renderer draws, for z-fighting checks with {@link Faces}. Positions
 * are recorded after the pose (the default {@code addVertex(Pose, ...)} transforms them), so a face lies where the
 * renderer puts it. Every four vertices of a {@link VertexFormat.Mode#QUADS} render type make a quad; an axis-aligned
 * rectangle becomes a {@link Faces.Face} facing the way its winding faces, and any other quad is counted in
 * {@link #ignored()}. Render types in other modes (lines) are not recorded.
 *
 * <p>
 * A face's key is its render type, the first vertex's colour and its sprite: the {@link SpriteLookup}'s name for the
 * quad's UV centre, or without one the quad's UV rectangle (so two different sprites of one atlas differ, and so do two
 * regions of one sprite).
 *
 * <p>
 * Test fixture; not api. Not thread-safe.
 */
public final class RecordingBuffers implements MultiBufferSource {
    private static final float EPSILON = 1.0E-5F;

    private final Map<RenderType, Recorder> recorders = new LinkedHashMap<>();
    private final @Nullable SpriteLookup sprites;

    /** Names the sprite a UV coordinate lies in, so faces key by sprite instead of UV rectangle. */
    @FunctionalInterface
    public interface SpriteLookup {
        /** The sprite's name at {@code (u, v)}. */
        String spriteAt(float u, float v);
    }

    /** Keys faces by UV rectangle. */
    public RecordingBuffers() {
        this.sprites = null;
    }

    /** Keys faces by the sprite {@code sprites} names. */
    public RecordingBuffers(SpriteLookup sprites) {
        this.sprites = sprites;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return recorders.computeIfAbsent(type, Recorder::new);
    }

    /** Every recorded axis-aligned quad as a face, in drawing order per render type. */
    public List<Faces.Face> faces() {
        List<Faces.Face> faces = new ArrayList<>();
        for (Recorder recorder : recorders.values()) {
            recorder.collect(faces);
        }
        return faces;
    }

    /** How many complete quads were not axis-aligned rectangles (rotated, sloped or degenerate). */
    public int ignored() {
        int ignored = 0;
        for (Recorder recorder : recorders.values()) {
            List<Faces.Face> scratch = new ArrayList<>();
            ignored += recorder.collect(scratch);
        }
        return ignored;
    }

    /** Forgets everything drawn so far. */
    public void clear() {
        recorders.clear();
    }

    private static final class Vertex {
        final float[] pos = new float[3];
        int argb = 0xFFFFFFFF;
        float u;
        float v;
    }

    private final class Recorder implements VertexConsumer {
        private final RenderType type;
        private final boolean quads;
        private final List<Vertex> vertices = new ArrayList<>();
        private @Nullable Vertex current;

        Recorder(RenderType type) {
            this.type = type;
            this.quads = type.mode() == VertexFormat.Mode.QUADS;
        }

        /** Adds this buffer's faces to {@code out} and returns how many quads it ignored. */
        int collect(List<Faces.Face> out) {
            if (!quads) {
                return 0;
            }
            int ignored = 0;
            for (int i = 0; i + 4 <= vertices.size(); i += 4) {
                Faces.@Nullable Face face = face(vertices.subList(i, i + 4), i / 4);
                if (face == null) {
                    ignored++;
                } else {
                    out.add(face);
                }
            }
            return ignored;
        }

        private Faces.@Nullable Face face(List<Vertex> quad, int index) {
            int axis = -1;
            for (int a = 0; a < 3; a++) {
                if (flat(quad, a)) {
                    if (axis >= 0) {
                        return null;
                    }
                    axis = a;
                }
            }
            if (axis < 0) {
                return null;
            }
            float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (Vertex vertex : quad) {
                for (int a = 0; a < 3; a++) {
                    min[a] = Math.min(min[a], vertex.pos[a]);
                    max[a] = Math.max(max[a], vertex.pos[a]);
                }
            }
            // A rectangle on the plane: every corner sits on the bounds of both in-plane axes.
            for (Vertex vertex : quad) {
                for (int a = 0; a < 3; a++) {
                    if (a != axis && Math.abs(vertex.pos[a] - min[a]) > EPSILON
                            && Math.abs(vertex.pos[a] - max[a]) > EPSILON) {
                        return null;
                    }
                }
            }
            // Front side by the winding: (v1 - v0) x (v2 - v0), as vanilla's FaceInfo orders a face's corners.
            float[] p0 = quad.get(0).pos;
            float[] p1 = quad.get(1).pos;
            float[] p2 = quad.get(2).pos;
            int b = (axis + 1) % 3;
            int c = (axis + 2) % 3;
            float normal = (p1[b] - p0[b]) * (p2[c] - p0[c]) - (p1[c] - p0[c]) * (p2[b] - p0[b]);
            if (Math.abs(normal) <= EPSILON * EPSILON) {
                return null;
            }
            Direction.Axis[] axes = {Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z};
            Direction facing = Direction.fromAxisAndDirection(axes[axis],
                    normal > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
            return Faces.Face.ofBox(type + " quad " + index, facing, min[0], min[1], min[2], max[0], max[1], max[2],
                    key(quad));
        }

        private String key(List<Vertex> quad) {
            float minU = Float.MAX_VALUE;
            float minV = Float.MAX_VALUE;
            float maxU = -Float.MAX_VALUE;
            float maxV = -Float.MAX_VALUE;
            for (Vertex vertex : quad) {
                minU = Math.min(minU, vertex.u);
                minV = Math.min(minV, vertex.v);
                maxU = Math.max(maxU, vertex.u);
                maxV = Math.max(maxV, vertex.v);
            }
            String sprite = sprites != null
                    ? sprites.spriteAt((minU + maxU) / 2, (minV + maxV) / 2)
                    : String.format(Locale.ROOT, "uv(%.4f, %.4f)-(%.4f, %.4f)", minU, minV, maxU, maxV);
            return String.format(Locale.ROOT, "%s #%08x %s", type, quad.get(0).argb, sprite);
        }

        private static boolean flat(List<Vertex> quad, int axis) {
            float first = quad.get(0).pos[axis];
            for (Vertex vertex : quad) {
                if (Math.abs(vertex.pos[axis] - first) > EPSILON) {
                    return false;
                }
            }
            return true;
        }

        private Vertex current() {
            Vertex vertex = current;
            if (vertex == null) {
                throw new IllegalStateException("Vertex data before addVertex");
            }
            return vertex;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (quads) {
                Vertex vertex = new Vertex();
                vertex.pos[0] = x;
                vertex.pos[1] = y;
                vertex.pos[2] = z;
                vertices.add(vertex);
                current = vertex;
            }
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            if (quads) {
                current().argb = (alpha & 0xFF) << 24 | (red & 0xFF) << 16 | (green & 0xFF) << 8 | (blue & 0xFF);
            }
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (quads) {
                Vertex vertex = current();
                vertex.u = u;
                vertex.v = v;
            }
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
    }
}
