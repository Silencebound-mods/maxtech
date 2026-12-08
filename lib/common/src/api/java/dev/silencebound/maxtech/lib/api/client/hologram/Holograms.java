package dev.silencebound.maxtech.lib.api.client.hologram;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws floating panels ({@link HologramPanel}), spinning item renders ({@link #drawItem}) and 3D bar charts
 * ({@link #drawChart}). A panel is a translucent backdrop in the panel's colour with an edge glow, faint scanlines and
 * a slow sweep, then the content through a {@link HologramPainter}. A panel switched on fades in over
 * {@link #FADE_IN_TICKS} ticks and fades out over {@link #FADE_OUT_TICKS} when switched off. Nothing is drawn while the
 * client's {@code holograms.shown} master switch is off ({@link #shown()}). Panels farther from the camera than the
 * client's {@code holograms.viewDistance} are skipped, and at most {@code holograms.maxPerChunk} panels of one chunk
 * are drawn per frame (Lib resets the count at the start of each frame). Quads use vanilla's position-colour
 * {@code debug_quads} type: translucent, depth-tested, no culling, no lightmap, so panels hide behind walls and light
 * nothing. Nothing a panel draws, painter content included, writes depth, so translucent blocks behind a panel (glass)
 * still show; the buffers a {@link HologramPainter} receives already do this. Client render thread only; nothing
 * allocates per frame.
 */
@ApiStatus.Experimental
public final class Holograms {
    /** How long the fade in after switching on lasts, in ticks. */
    public static final int FADE_IN_TICKS = 4;
    /** How long the fade out after switching off lasts, in ticks. */
    public static final int FADE_OUT_TICKS = 4;
    /** Default of the client's {@code holograms.viewDistance}, in blocks. */
    public static final int DEFAULT_VIEW_DISTANCE = 48;
    /** Default of the client's {@code holograms.maxPerChunk}. */
    public static final int DEFAULT_MAX_PER_CHUNK = 16;
    /** Lift of the content off the backdrop, in blocks, so the two never fight for depth. */
    private static final float CONTENT_LIFT = 0.004F;
    private static final float SCANLINE_STEP = 1F / 16F;
    /** Share of an item render's height its label strip takes. */
    private static final float LABEL_SHARE = 0.2F;
    /** A spinning render turns once every six seconds. */
    private static final float SPIN_DEGREES_PER_TICK = 3F;

    private static volatile IntSupplier viewDistance = () -> DEFAULT_VIEW_DISTANCE;
    private static volatile IntSupplier maxPerChunk = () -> DEFAULT_MAX_PER_CHUNK;
    private static volatile BooleanSupplier shown = () -> true;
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

    /** Sets where the master switch is read from; Lib calls it once at client init with its client config. */
    @ApiStatus.Internal
    public static void setShownSource(BooleanSupplier source) {
        shown = source;
    }

    /**
     * Whether the client shows holograms at all (its {@code holograms.shown} master switch, on by default). While off,
     * {@link #draw}, {@link #drawItem} and {@link #drawChart} draw nothing and return false. Client thread.
     */
    public static boolean shown() {
        return shown.getAsBoolean();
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
     * How visible a panel is at {@code time}, 0 to 1: 1 while on, 0 while off, and in between a smooth fade over
     * {@link #FADE_IN_TICKS} ticks after it was switched on ({@link #FADE_OUT_TICKS} after off). It only rises while
     * fading in and only falls while fading out. Pure; any thread.
     *
     * @param changedAt
     *            game time of the last switch ({@link HologramPanel#changedAt()})
     * @param time
     *            game time in ticks plus the partial tick
     */
    public static float visibility(boolean on, long changedAt, float time) {
        float since = changedAt == Long.MIN_VALUE ? Float.MAX_VALUE : time - changedAt;
        int length = on ? FADE_IN_TICKS : FADE_OUT_TICKS;
        if (since >= length || since < 0) {
            return on ? 1F : 0F;
        }
        float t = since / length;
        float eased = t * t * (3F - 2F * t);
        return on ? eased : 1F - eased;
    }

    /**
     * Counts one panel drawn in chunk {@code chunk} ({@code ChunkPos.toLong}) this frame and says whether it is within
     * the cap. The key must be the chunk of the block the panel belongs to, not of where the panel floats, so one
     * chunk's projectors share one cap however far their panels reach.
     */
    public static boolean claim(long chunk) {
        int count = DRAWN.addTo(chunk, 1) + 1;
        return count <= maxPerChunk.getAsInt();
    }

    /**
     * Draws {@code panel}: its backdrop, then {@code painter}'s content while it is at least half visible. Skips a
     * panel beyond the view distance, past its chunk's cap or fully faded, and every panel while holograms are hidden
     * ({@link #shown()}). Returns whether anything was drawn.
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
        float visible = visible(panel, cameraX, cameraY, cameraZ, chunk, time);
        if (visible <= 0F) {
            return false;
        }
        float w = panel.width();
        float h = panel.height();
        pose.pushPose();
        place(pose, panel, cameraX, cameraZ);
        pose.translate(-w / 2, 0F, 0F);
        MultiBufferSource flat = NoDepthWrite.over(buffers);
        backdrop(pose.last().pose(), flat.getBuffer(RenderType.debugQuads()), panel, w, h, visible, time);
        if (visible >= 0.5F) {
            pose.translate(0F, 0F, CONTENT_LIFT);
            painter.paint(pose, flat, w, h, time);
        }
        pose.popPose();
        return true;
    }

    /**
     * Draws {@code stack} as a slowly spinning, gently bobbing render filling the upper part of {@code panel}'s area
     * (no backdrop), lit full bright, and {@code label}'s content in a strip along the bottom fifth, turned like a
     * panel. The same view distance, cap and fade apply as for {@link #draw}; an empty stack draws only the label.
     */
    public static boolean drawItem(PoseStack pose, MultiBufferSource buffers, HologramPanel panel, ItemStack stack,
            double cameraX, double cameraY, double cameraZ, long chunk, float time, HologramPainter label) {
        float visible = visible(panel, cameraX, cameraY, cameraZ, chunk, time);
        if (visible < 0.5F) {
            return visible > 0F;
        }
        float w = panel.width();
        float h = panel.height();
        float strip = h * LABEL_SHARE;
        float size = Math.min(w, h - strip) * 0.9F;
        Level level = Minecraft.getInstance().level;
        if (!stack.isEmpty()) {
            pose.pushPose();
            pose.translate(panel.anchorX(),
                    panel.anchorY() + strip + (h - strip) / 2 + (float) Math.sin(time / 12F) * 0.04F * size,
                    panel.anchorZ());
            pose.mulPose(ROTATION.rotationY((float) Math.toRadians((time * SPIN_DEGREES_PER_TICK) % 360F)));
            pose.scale(size, size, size);
            Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buffers, level, 0);
            pose.popPose();
        }
        pose.pushPose();
        place(pose, panel, cameraX, cameraZ);
        pose.translate(-w / 2, 0F, 0F);
        label.paint(pose, NoDepthWrite.over(buffers), w, strip, time);
        pose.popPose();
        return true;
    }

    /**
     * Draws {@code chart} as translucent columns rising from {@code panel}'s anchor, side by side across its width and
     * as tall as its height at a share of 1, turned like a panel, with a faint base plate. Eases the chart's columns
     * first ({@link HologramChart#ease}). The same view distance, cap and fade apply as for {@link #draw}.
     */
    public static boolean drawChart(PoseStack pose, MultiBufferSource buffers, HologramPanel panel, HologramChart chart,
            double cameraX, double cameraY, double cameraZ, long chunk, float time) {
        chart.ease(time);
        float visible = visible(panel, cameraX, cameraY, cameraZ, chunk, time);
        if (visible <= 0F) {
            return false;
        }
        float w = panel.width();
        float h = panel.height();
        int count = Math.max(1, chart.count());
        float slot = w / count;
        float depth = Math.min(slot * 0.7F, 0.6F);
        int rgb = panel.colour();
        pose.pushPose();
        place(pose, panel, cameraX, cameraZ);
        pose.translate(-w / 2, 0F, 0F);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer buffer = NoDepthWrite.over(buffers).getBuffer(RenderType.debugQuads());
        flat(matrix, buffer, 0, -depth / 2 - 0.05F, w, depth / 2 + 0.05F, 0.002F, argb(rgb, 0x20, visible));
        int side = argb(rgb, 0x48, visible);
        int top = argb(rgb, 0xA0, visible);
        for (int i = 0; i < chart.count(); i++) {
            float height = h * chart.shown(i);
            if (height <= 0.001F) {
                continue;
            }
            float x0 = i * slot + slot * 0.15F;
            float x1 = x0 + slot * 0.7F;
            column(matrix, buffer, x0, x1, -depth / 2, depth / 2, height, side, top);
        }
        pose.popPose();
        return true;
    }

    /**
     * How visible {@code panel} is this frame, after the view distance, the fade and its chunk's cap; 0 when it is not
     * drawn.
     */
    private static float visible(HologramPanel panel, double cameraX, double cameraY, double cameraZ, long chunk,
            float time) {
        if (!shown()) {
            return 0F;
        }
        double dx = cameraX - panel.anchorX();
        double dy = cameraY - (panel.anchorY() + panel.height() / 2);
        double dz = cameraZ - panel.anchorZ();
        double range = viewDistance();
        if (dx * dx + dy * dy + dz * dz > range * range) {
            return 0F;
        }
        float visible = visibility(panel.on(), panel.changedAt(), time);
        return visible <= 0F || !claim(chunk) ? 0F : visible;
    }

    /** Moves the pose to the anchor and turns it as the panel turns: x to its right, y up, z out of its front. */
    private static void place(PoseStack pose, HologramPanel panel, double cameraX, double cameraZ) {
        float yaw = panel.facePlayer()
                ? (float) Math.atan2(cameraX - panel.anchorX(), cameraZ - panel.anchorZ())
                : (float) Math.toRadians(panel.yaw());
        pose.translate(panel.anchorX(), panel.anchorY(), panel.anchorZ());
        pose.mulPose(ROTATION.rotationYXZ(yaw, (float) Math.toRadians(-panel.tilt()), 0F));
    }

    /** A column's four sides and top; no bottom, it stands on the base plate. */
    private static void column(Matrix4f matrix, VertexConsumer buffer, float x0, float x1, float z0, float z1,
            float height, int side, int top) {
        face(matrix, buffer, x0, 0, z1, x1, 0, z1, x1, height, z1, x0, height, z1, side);
        face(matrix, buffer, x1, 0, z0, x0, 0, z0, x0, height, z0, x1, height, z0, side);
        face(matrix, buffer, x0, 0, z0, x0, 0, z1, x0, height, z1, x0, height, z0, side);
        face(matrix, buffer, x1, 0, z1, x1, 0, z0, x1, height, z0, x1, height, z1, side);
        flat(matrix, buffer, x0, z0, x1, z1, height, top);
    }

    /** A horizontal quad at height {@code y}. */
    private static void flat(Matrix4f matrix, VertexConsumer buffer, float x0, float z0, float x1, float z1, float y,
            int argb) {
        face(matrix, buffer, x0, y, z1, x1, y, z1, x1, y, z0, x0, y, z0, argb);
    }

    private static void face(Matrix4f matrix, VertexConsumer buffer, float ax, float ay, float az, float bx, float by,
            float bz, float cx, float cy, float cz, float dx, float dy, float dz, int argb) {
        vertex(matrix, buffer, ax, ay, az, argb);
        vertex(matrix, buffer, bx, by, bz, argb);
        vertex(matrix, buffer, cx, cy, cz, argb);
        vertex(matrix, buffer, dx, dy, dz, argb);
    }

    private static void backdrop(Matrix4f matrix, VertexConsumer buffer, HologramPanel panel, float w, float h,
            float visible, float time) {
        int rgb = panel.colour();
        float edge = Math.min(0.03F, 0.02F * Math.min(w, h) + 0.01F);
        float halo = edge * 2.5F;
        boolean bright = panel.highlighted();
        quad(matrix, buffer, 0, 0, w, h, argb(rgb, bright ? 0x2C : 0x1C, visible));
        // The glow: a bright edge and a faint halo just outside it.
        int glow = argb(rgb, bright ? 0xE0 : 0x80, visible);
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
        vertex(matrix, buffer, x, y, 0F, argb);
    }

    private static void vertex(Matrix4f matrix, VertexConsumer buffer, float x, float y, float z, int argb) {
        matrix.transformPosition(x, y, z, CORNER);
        buffer.addVertex(CORNER.x(), CORNER.y(), CORNER.z()).setColor(argb);
    }
}
