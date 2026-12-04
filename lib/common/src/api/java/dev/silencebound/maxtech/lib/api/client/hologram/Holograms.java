package dev.silencebound.maxtech.lib.api.client.hologram;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.function.IntSupplier;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws floating panels ({@link HologramPanel}): a translucent backdrop in the panel's colour with an edge glow, faint
 * scanlines and a slow sweep, then the content through a {@link HologramPainter}. A panel switched on flickers in over
 * {@link #FLICKER_TICKS} ticks and flickers out when switched off. Panels farther from the camera than the client's
 * {@code holograms.viewDistance} are skipped, and at most {@code holograms.maxPerChunk} panels of one chunk are drawn
 * per frame (Lib resets the count at the start of each frame). Quads use vanilla's position-colour {@code debug_quads}
 * type: translucent, depth-tested, no culling, no lightmap, so panels hide behind walls and light nothing. Client
 * render thread only; nothing allocates per frame.
 */
@ApiStatus.Experimental
public final class Holograms {
    /** How long the power-up flicker lasts, in ticks. */
    public static final int FLICKER_TICKS = 12;
    /** How long the flicker off lasts, in ticks. */
    public static final int FADE_TICKS = 8;
    /** Default of the client's {@code holograms.viewDistance}, in blocks. */
    public static final int DEFAULT_VIEW_DISTANCE = 48;
    /** Default of the client's {@code holograms.maxPerChunk}. */
    public static final int DEFAULT_MAX_PER_CHUNK = 16;
    /** Lift of the content off the backdrop, in blocks, so the two never fight for depth. */
    private static final float CONTENT_LIFT = 0.004F;
    private static final float SCANLINE_STEP = 1F / 16F;

    private static volatile IntSupplier viewDistance = () -> DEFAULT_VIEW_DISTANCE;
    private static volatile IntSupplier maxPerChunk = () -> DEFAULT_MAX_PER_CHUNK;
    private static final Long2IntOpenHashMap DRAWN = new Long2IntOpenHashMap();
    private static final Quaternionf ROTATION = new Quaternionf();
    private static final Vector3f CORNER = new Vector3f();

    private Holograms() {
    }

    /** Sets where the limits are read from; Lib calls it once at client init with its client config. */
    @ApiStatus.Internal
    public static void setLimits(IntSupplier viewDistanceSource, IntSupplier maxPerChunkSource) {
        viewDistance = viewDistanceSource;
        maxPerChunk = maxPerChunkSource;
    }

    /** Starts a frame: every chunk may draw its panels again. Lib calls it once per frame. */
    @ApiStatus.Internal
    public static void beginFrame() {
        DRAWN.clear();
    }

    /** The client's view distance for panels, in blocks. */
    public static int viewDistance() {
        return viewDistance.getAsInt();
    }

    /**
     * How visible a panel is at {@code time}, 0 to 1: 1 while on, 0 while off, and in between a flicker of on and off
     * frames for {@link #FLICKER_TICKS} ticks after it was switched on ({@link #FADE_TICKS} after off). Pure; any
     * thread.
     *
     * @param changedAt
     *            game time of the last switch ({@link HologramPanel#changedAt()})
     * @param time
     *            game time in ticks plus the partial tick
     */
    public static float visibility(boolean on, long changedAt, float time) {
        float since = changedAt == Long.MIN_VALUE ? Float.MAX_VALUE : time - changedAt;
        if (on) {
            if (since >= FLICKER_TICKS || since < 0) {
                return 1F;
            }
            // Two short drop-outs, then a steady ramp up.
            int step = (int) since;
            return step == 2 || step == 3 || step == 6 ? 0F : 0.35F + 0.65F * since / FLICKER_TICKS;
        }
        if (since >= FADE_TICKS || since < 0) {
            return 0F;
        }
        int step = (int) since;
        return step % 2 == 1 ? 0F : 0.8F * (1F - since / FADE_TICKS);
    }

    /**
     * Counts one panel drawn in chunk {@code chunk} ({@code ChunkPos.toLong}) this frame and says whether it is within
     * the cap.
     */
    public static boolean claim(long chunk) {
        int count = DRAWN.addTo(chunk, 1) + 1;
        return count <= maxPerChunk.getAsInt();
    }

    /**
     * Draws {@code panel}: its backdrop, then {@code painter}'s content while it is at least half visible. Skips a
     * panel beyond the view distance, past its chunk's cap or fully faded. Returns whether anything was drawn.
     *
     * @param cameraX
     *            the camera's position relative to the pose's origin, as the anchor is
     * @param chunk
     *            the chunk the panel belongs to ({@code ChunkPos.toLong} of its block), for the per-chunk cap
     * @param time
     *            game time in ticks plus the partial tick
     */
    public static boolean draw(PoseStack pose, MultiBufferSource buffers, HologramPanel panel, double cameraX,
            double cameraY, double cameraZ, long chunk, float time, HologramPainter painter) {
        double dx = cameraX - panel.anchorX();
        double dy = cameraY - (panel.anchorY() + panel.height() / 2);
        double dz = cameraZ - panel.anchorZ();
        double range = viewDistance();
        if (dx * dx + dy * dy + dz * dz > range * range) {
            return false;
        }
        float visible = visibility(panel.on(), panel.changedAt(), time);
        if (visible <= 0F || !claim(chunk)) {
            return false;
        }
        float yaw = panel.facePlayer() ? (float) Math.atan2(dx, dz) : (float) Math.toRadians(panel.yaw());
        float w = panel.width();
        float h = panel.height();
        pose.pushPose();
        pose.translate(panel.anchorX(), panel.anchorY(), panel.anchorZ());
        pose.mulPose(ROTATION.rotationYXZ(yaw, (float) Math.toRadians(-panel.tilt()), 0F));
        pose.translate(-w / 2, 0F, 0F);
        backdrop(pose.last().pose(), buffers.getBuffer(RenderType.debugQuads()), panel, w, h, visible, time);
        if (visible >= 0.5F) {
            pose.translate(0F, 0F, CONTENT_LIFT);
            painter.paint(pose, buffers, w, h, time);
        }
        pose.popPose();
        return true;
    }

    private static void backdrop(Matrix4f matrix, VertexConsumer buffer, HologramPanel panel, float w, float h,
            float visible, float time) {
        int rgb = panel.colour();
        float edge = Math.min(0.03F, 0.02F * Math.min(w, h) + 0.01F);
        float halo = edge * 2.5F;
        quad(matrix, buffer, 0, 0, w, h, argb(rgb, 0x1C, visible));
        // The glow: a bright edge and a faint halo just outside it.
        int glow = argb(rgb, 0x80, visible);
        quad(matrix, buffer, 0, 0, w, edge, glow);
        quad(matrix, buffer, 0, h - edge, w, h, glow);
        quad(matrix, buffer, 0, edge, edge, h - edge, glow);
        quad(matrix, buffer, w - edge, edge, w, h - edge, glow);
        int faint = argb(rgb, 0x22, visible);
        quad(matrix, buffer, -halo, -halo, w + halo, 0, faint);
        quad(matrix, buffer, -halo, h, w + halo, h + halo, faint);
        quad(matrix, buffer, -halo, 0, 0, h, faint);
        quad(matrix, buffer, w, 0, w + halo, h, faint);
        if (!panel.scanlines()) {
            return;
        }
        int line = argb(rgb, 0x12, visible);
        float thin = SCANLINE_STEP / 4;
        for (float y = SCANLINE_STEP; y < h - edge; y += SCANLINE_STEP) {
            quad(matrix, buffer, edge, y, w - edge, y + thin, line);
        }
        // A brighter band that sweeps up the panel every four seconds.
        float band = Math.min(0.12F, h / 8);
        float sweep = (time % 80F) / 80F * (h - band);
        quad(matrix, buffer, edge, sweep, w - edge, sweep + band, argb(rgb, 0x16, visible));
    }

    private static int argb(int rgb, int alpha, float visible) {
        return ((int) (alpha * visible) << 24) | rgb;
    }

    private static void quad(Matrix4f matrix, VertexConsumer buffer, float x0, float y0, float x1, float y1, int argb) {
        vertex(matrix, buffer, x0, y0, argb);
        vertex(matrix, buffer, x1, y0, argb);
        vertex(matrix, buffer, x1, y1, argb);
        vertex(matrix, buffer, x0, y1, argb);
    }

    /** Transforms into a reused vector: {@code addVertex(Matrix4f, ...)} would allocate one per vertex. */
    private static void vertex(Matrix4f matrix, VertexConsumer buffer, float x, float y, int argb) {
        matrix.transformPosition(x, y, 0F, CORNER);
        buffer.addVertex(CORNER.x(), CORNER.y(), CORNER.z()).setColor(argb);
    }
}
