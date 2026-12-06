package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jspecify.annotations.Nullable;

/**
 * Draws only the part of a model below a scan line (FM3 item 11, 4C: the vat's mob built part by part): a buffer source
 * that passes on every quad whose lowest corner is at or below {@link #over}'s limit and drops the rest, so each face
 * of a part shows once the line reaches its bottom. Works on the positions as the renderer hands them over, which in a
 * block entity renderer are the level's axes moved to the camera (vanilla's pose stack there holds no camera turn), so
 * the limit is a height in the same space. Quads only (entity render types). One instance is reused: four vertices are
 * kept in arrays and nothing is allocated per vertex. Client render thread only.
 */
final class ScanClip implements MultiBufferSource, VertexConsumer {
    private static final int COLOUR = 1;
    private static final int UV = 2;
    private static final int UV1 = 4;
    private static final int UV2 = 8;
    private static final int NORMAL = 16;

    private @Nullable MultiBufferSource source;
    private @Nullable VertexConsumer out;
    private float limit;
    private final float[] position = new float[12];
    private final int[] colour = new int[16];
    private final float[] uv = new float[8];
    private final int[] uv1 = new int[8];
    private final int[] uv2 = new int[8];
    private final float[] normal = new float[12];
    private final int[] set = new int[4];
    /** Vertices of the current quad begun so far, 0 to 4. */
    private int count;

    /** This clip over {@code buffers}, passing quads that reach down to {@code height} or lower. */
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
            float low = Math.min(Math.min(position[1], position[4]), Math.min(position[7], position[10]));
            if (low <= limit) {
                for (int i = 0; i < 4; i++) {
                    emit(target, i);
                }
            }
        }
        count = 0;
    }

    private void emit(VertexConsumer target, int i) {
        target.addVertex(position[i * 3], position[i * 3 + 1], position[i * 3 + 2]);
        int bits = set[i];
        if ((bits & COLOUR) != 0) {
            target.setColor(colour[i * 4], colour[i * 4 + 1], colour[i * 4 + 2], colour[i * 4 + 3]);
        }
        if ((bits & UV) != 0) {
            target.setUv(uv[i * 2], uv[i * 2 + 1]);
        }
        if ((bits & UV1) != 0) {
            target.setUv1(uv1[i * 2], uv1[i * 2 + 1]);
        }
        if ((bits & UV2) != 0) {
            target.setUv2(uv2[i * 2], uv2[i * 2 + 1]);
        }
        if ((bits & NORMAL) != 0) {
            target.setNormal(normal[i * 3], normal[i * 3 + 1], normal[i * 3 + 2]);
        }
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if (count == 4) {
            flush();
        }
        int i = count++;
        position[i * 3] = x;
        position[i * 3 + 1] = y;
        position[i * 3 + 2] = z;
        set[i] = 0;
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        int i = count - 1;
        if (i >= 0) {
            colour[i * 4] = red;
            colour[i * 4 + 1] = green;
            colour[i * 4 + 2] = blue;
            colour[i * 4 + 3] = alpha;
            set[i] |= COLOUR;
        }
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        int i = count - 1;
        if (i >= 0) {
            uv[i * 2] = u;
            uv[i * 2 + 1] = v;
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
            normal[i * 3] = x;
            normal[i * 3 + 1] = y;
            normal[i * 3 + 2] = z;
            set[i] |= NORMAL;
        }
        return this;
    }
}
