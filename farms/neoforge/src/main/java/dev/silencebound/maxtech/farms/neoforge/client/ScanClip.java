package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.silencebound.maxtech.farms.vat.QuadCut;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jspecify.annotations.Nullable;

/**
 * Draws only the part of a model below a scan line (FM3 items 11 and 12, the vat's mob built part by part): a buffer
 * source that cuts every quad at the line. A quad wholly below passes unchanged, one wholly above is dropped, and one
 * the line crosses becomes the polygon below it ({@link QuadCut}: positions, uv, normal and colour interpolated, so
 * textures don't stretch), emitted as one or two quads. The caller snaps the line to model pixels, so the mob grows row
 * by row. Works on the positions as the renderer hands them over, which in a block entity renderer are the level's axes
 * moved to the camera (vanilla's pose stack there holds no camera turn), so the limit is a height in the same space.
 * Quads only (entity render types). One instance is reused: the vertices are kept in arrays and nothing is allocated
 * per vertex. Client render thread only.
 */
final class ScanClip implements MultiBufferSource, VertexConsumer {
    private static final int COLOUR = 1;
    private static final int UV = 2;
    private static final int UV1 = 4;
    private static final int UV2 = 8;
    private static final int NORMAL = 16;
    private static final int S = QuadCut.STRIDE;

    private @Nullable MultiBufferSource source;
    private @Nullable VertexConsumer out;
    private float limit;
    /** The current quad's vertices as {@link QuadCut} reads them. */
    private final float[] quad = new float[4 * S];
    private final float[] cut = new float[QuadCut.MAX_VERTICES * S];
    private final int[] from = new int[QuadCut.MAX_VERTICES];
    private final int[] uv1 = new int[8];
    private final int[] uv2 = new int[8];
    private final int[] set = new int[4];
    /** Vertices of the current quad begun so far, 0 to 4. */
    private int count;

    /** This clip over {@code buffers}, keeping what is at or below the height {@code height}. */
    MultiBufferSource over(MultiBufferSource buffers, float height) {
        source = buffers;
        out = null;
        limit = height;
        count = 0;
        return this;
    }

    /** Passes on the last quad if it is below the line and lets go of the buffers. */
    void finish() {
        flush();
        out = null;
        source = null;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        // A buffer source may end the previous type's batch when asked for another: finish the quad first.
        flush();
        MultiBufferSource buffers = source;
        if (buffers == null) {
            throw new IllegalStateException("ScanClip used outside over/finish");
        }
        out = buffers.getBuffer(type);
        return this;
    }

    private void flush() {
        VertexConsumer target = out;
        if (count == 4 && target != null) {
            int n = QuadCut.cut(quad, limit, cut, from);
            if (n >= 3) {
                emit(target, 0, 1, 2, n == 3 ? 2 : 3);
                if (n == 5) {
                    emit(target, 0, 3, 4, 4);
                }
            }
        }
        count = 0;
    }

    private void emit(VertexConsumer target, int a, int b, int c, int d) {
        emit(target, a);
        emit(target, b);
        emit(target, c);
        emit(target, d);
    }

    private void emit(VertexConsumer target, int i) {
        int o = i * S;
        target.addVertex(cut[o + QuadCut.X], cut[o + QuadCut.Y], cut[o + QuadCut.Z]);
        int origin = from[i];
        int bits = set[origin];
        if ((bits & COLOUR) != 0) {
            target.setColor(Math.round(cut[o + QuadCut.R]), Math.round(cut[o + QuadCut.G]),
                    Math.round(cut[o + QuadCut.B]), Math.round(cut[o + QuadCut.A]));
        }
        if ((bits & UV) != 0) {
            target.setUv(cut[o + QuadCut.U], cut[o + QuadCut.V]);
        }
        if ((bits & UV1) != 0) {
            target.setUv1(uv1[origin * 2], uv1[origin * 2 + 1]);
        }
        if ((bits & UV2) != 0) {
            target.setUv2(uv2[origin * 2], uv2[origin * 2 + 1]);
        }
        if ((bits & NORMAL) != 0) {
            target.setNormal(cut[o + QuadCut.NX], cut[o + QuadCut.NY], cut[o + QuadCut.NZ]);
        }
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if (count == 4) {
            flush();
        }
        int i = count++;
        int o = i * S;
        quad[o + QuadCut.X] = x;
        quad[o + QuadCut.Y] = y;
        quad[o + QuadCut.Z] = z;
        set[i] = 0;
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        int i = count - 1;
        if (i >= 0) {
            int o = i * S;
            quad[o + QuadCut.R] = red;
            quad[o + QuadCut.G] = green;
            quad[o + QuadCut.B] = blue;
            quad[o + QuadCut.A] = alpha;
            set[i] |= COLOUR;
        }
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        int i = count - 1;
        if (i >= 0) {
            quad[i * S + QuadCut.U] = u;
            quad[i * S + QuadCut.V] = v;
            set[i] |= UV;
        }
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        int i = count - 1;
        if (i >= 0) {
            uv1[i * 2] = u;
            uv1[i * 2 + 1] = v;
            set[i] |= UV1;
        }
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        int i = count - 1;
        if (i >= 0) {
            uv2[i * 2] = u;
            uv2[i * 2 + 1] = v;
            set[i] |= UV2;
        }
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        int i = count - 1;
        if (i >= 0) {
            int o = i * S;
            quad[o + QuadCut.NX] = x;
            quad[o + QuadCut.NY] = y;
            quad[o + QuadCut.NZ] = z;
            set[i] |= NORMAL;
        }
        return this;
    }
}
