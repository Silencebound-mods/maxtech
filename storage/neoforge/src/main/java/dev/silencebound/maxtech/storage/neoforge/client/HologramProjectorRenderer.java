package dev.silencebound.maxtech.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPainter;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPanel;
import dev.silencebound.maxtech.lib.api.client.hologram.Holograms;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.DisplayWalls;
import dev.silencebound.maxtech.storage.display.client.ScreenPainter;
import dev.silencebound.maxtech.storage.hologram.HologramProjectorBlockEntity;
import dev.silencebound.maxtech.storage.hologram.ProjectorSettings;
import dev.silencebound.maxtech.storage.shim.render.SubmitNodeCollector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Draws a projector group's panel through Lib's hologram renderer ({@link Holograms}): only the lead draws, above the
 * group's top middle, at the offsets and angles of its settings, with what a display of the same settings shows
 * ({@link ScreenPainter}) as the content. Each projector keeps its {@link HologramPanel} and screen frame in its render
 * data, made again only when the size changes, and the collector is made once per buffer source, so a frame allocates
 * nothing. Client render thread; vanilla and Blaze3D only.
 */
final class HologramProjectorRenderer implements BlockEntityRenderer<HologramProjectorBlockEntity>, HologramPainter {
    private final Font font;
    private @Nullable MultiBufferSource collectorBuffers;
    private @Nullable SubmitNodeCollector collector;
    /** What {@link #paint} draws, set just before {@link Holograms#draw}. */
    private @Nullable Projection current;

    /** One projector's panel and the frame its content is laid out in. */
    private static final class Projection {
        final HologramPanel panel = new HologramPanel();
        ScreenPainter.Frame frame = new ScreenPainter.Frame(0, 0, 0, Direction.SOUTH, 1, 1, 0);
        @Nullable
        DisplayView view;
        DisplaySettings settings = DisplaySettings.DEFAULT;
        long gameTime;
        /** Game time the view last took a sample; once per tick at most. */
        long sampledAt = Long.MIN_VALUE;
    }

    HologramProjectorRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    @Override
    public void render(HologramProjectorBlockEntity projector, float partialTicks, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        if (!projector.isLead() || projector.getLevel() == null) {
            return;
        }
        Projection projection = projection(projector);
        ProjectorSettings placement = projector.projector();
        DisplaySettings settings = projector.settings();
        long gameTime = projector.getLevel().getGameTime();
        float time = gameTime + partialTicks;
        DisplayView view = projector.view();
        Direction facing = projector.facing();
        Direction right = DisplayWalls.right(facing);
        // From the group's top middle, along the panel's right, up and out of its front.
        float across = (projector.groupColumns() - 1) / 2F + placement.offsetX() / 10F;
        float out = placement.distance() / 10F;
        float x = 0.5F + right.getStepX() * across + facing.getStepX() * out;
        float z = 0.5F + right.getStepZ() * across + facing.getStepZ() * out;
        float y = projector.groupRows() + placement.offsetY() / 10F;
        int w = placement.width();
        int h = placement.height();
        if (projection.frame.width() != w || projection.frame.height() != h) {
            projection.frame = new ScreenPainter.Frame(0, 0, 0, Direction.SOUTH, w, h, 0);
        }
        projection.view = view;
        projection.settings = settings;
        projection.gameTime = gameTime;
        projection.panel.anchor(x, y, z).size(w, h).angles(-facing.toYRot() + placement.yaw(), placement.tilt())
                .facePlayer(placement.facePlayer()).colour(settings.accentColour()).scanlines(placement.scanlines())
                .power(projector.lit(), gameTime);
        BlockPos pos = projector.getBlockPos();
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        current = projection;
        prepareCollector(buffers);
        Holograms.draw(pose, buffers, projection.panel, camera.x - pos.getX(), camera.y - pos.getY(),
                camera.z - pos.getZ(), ChunkPos.asLong(pos), time, this);
        current = null;
    }

    private static Projection projection(HologramProjectorBlockEntity projector) {
        if (projector.renderData() instanceof Projection existing) {
            return existing;
        }
        Projection made = new Projection();
        projector.setRenderData(made);
        return made;
    }

    /** One collector per buffer source: vanilla hands block entity renderers the same one every frame. */
    // Identity says whether the buffers are the ones the collector writes into.
    @SuppressWarnings("ReferenceEquality")
    private void prepareCollector(MultiBufferSource buffers) {
        if (collectorBuffers != buffers || collector == null) {
            collectorBuffers = buffers;
            collector = SubmitNodeCollector.of(buffers, font, false);
        }
    }

    /** The panel's content: what a display with the lead's settings shows, laid out in the panel's plane. */
    @Override
    public void paint(PoseStack pose, MultiBufferSource buffers, float width, float height, float time) {
        Projection projection = current;
        SubmitNodeCollector target = collector;
        DisplayView view = projection == null ? null : projection.view;
        if (projection != null && target != null && view != null) {
            // Sampled here, past the distance and per-chunk cut-offs, and once per tick, not once per frame. A history
            // chart's points come from the server's record only.
            if (projection.sampledAt != projection.gameTime
                    && projection.settings.source() != DisplaySourceKind.HISTORY) {
                projection.sampledAt = projection.gameTime;
                view.sample(projection.gameTime,
                        Math.max(1, projection.settings.windowSeconds() * 20 / DisplayView.SAMPLES));
            }
            ScreenPainter.submit(pose, target, font, projection.frame, view, projection.settings, time);
        }
    }

    @Override
    public boolean shouldRenderOffScreen(HologramProjectorBlockEntity projector) {
        return true;
    }

    /** Lib applies the client's own, shorter view distance from the panel ({@code holograms.viewDistance}). */
    @Override
    public int getViewDistance() {
        return 64;
    }

    // PLATFORM-LEAK: not common code; NeoForge's IBlockEntityRendererExtension sizes the frustum check to the panel.
    @Override
    public AABB getRenderBoundingBox(HologramProjectorBlockEntity projector) {
        BlockPos pos = projector.getBlockPos();
        if (!projector.isLead()) {
            return new AABB(pos);
        }
        ProjectorSettings placement = projector.projector();
        double reach = projector.groupColumns() + Math.max(placement.width(), placement.height())
                + (Math.abs(placement.offsetX()) + Math.abs(placement.distance())) / 10.0 + 1;
        double top = projector.groupRows() + Math.max(0, placement.offsetY()) / 10.0
                + Math.max(placement.width(), placement.height()) + 1;
        return new AABB(pos.getX() - reach, pos.getY() - 2, pos.getZ() - reach, pos.getX() + 1 + reach,
                pos.getY() + top, pos.getZ() + 1 + reach);
    }
}
