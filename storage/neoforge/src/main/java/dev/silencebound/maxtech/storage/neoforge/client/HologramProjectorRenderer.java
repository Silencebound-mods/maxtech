package dev.silencebound.maxtech.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.api.client.gui.StatusPalette;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramChart;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPainter;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPanel;
import dev.silencebound.maxtech.lib.api.client.hologram.Holograms;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.client.ScreenPainter;
import dev.silencebound.maxtech.storage.hologram.HologramProjectorBlockEntity;
import dev.silencebound.maxtech.storage.hologram.ProjectorGeometry;
import dev.silencebound.maxtech.storage.hologram.ProjectorRules;
import dev.silencebound.maxtech.storage.hologram.ProjectorSettings;
import dev.silencebound.maxtech.storage.hologram.client.ProjectionData;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import dev.silencebound.maxtech.storage.shim.render.SubmitNodeCollector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Draws a projector group's projection through Lib's hologram renderer ({@link Holograms}): only the lead draws, above
 * the group's top middle, at the offsets and angles of its settings, in its style: a panel with what a display of the
 * same settings shows ({@link ScreenPainter}), a spinning render of the item it shows with the value below, or 3D bar
 * columns of its values ({@link ProjectionData}); a logic rule may hide it, tone it, or set its item or columns
 * ({@link ProjectorRules}). Each projector keeps its {@link HologramPanel} and screen frame in its render data, made
 * again only when the size changes, and the collector is made once per buffer source, so a frame allocates nothing.
 * Client render thread; vanilla and Blaze3D only.
 */
final class HologramProjectorRenderer implements BlockEntityRenderer<HologramProjectorBlockEntity>, HologramPainter {
    /** Placement of the panel being drawn; render thread only. */
    private static final ProjectorGeometry GEOMETRY = new ProjectorGeometry();
    /** Ticks a pressed button panel stays lit up. */
    private static final int PRESS_TICKS = 6;
    private final Font font;
    private @Nullable MultiBufferSource collectorBuffers;
    private @Nullable SubmitNodeCollector collector;
    /** What {@link #paint} draws, set just before {@link Holograms#draw}. */
    private @Nullable Projection current;
    private final HologramPainter labelPainter = this::paintLabel;

    /** One projector's panel and the frame its content is laid out in. */
    private static final class Projection {
        final HologramPanel panel = new HologramPanel();
        ScreenPainter.Frame frame = new ScreenPainter.Frame(0, 0, 0, Direction.SOUTH, 1, 1, 0);
        @Nullable
        DisplayView view;
        DisplaySettings settings = DisplaySettings.DEFAULT;
        final HologramChart chart = new HologramChart();
        /** The spinning render's stack, made again only when the item changes. */
        ItemStack stack = ItemStack.EMPTY;
        /** The value under the spinning render, made again only when it changes. */
        long labelValue = Long.MIN_VALUE;
        FormattedCharSequence label = FormattedCharSequence.EMPTY;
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
        BlockPos pos = projector.getBlockPos();
        ProjectorGeometry geometry = GEOMETRY.set(pos, projector.facing(), projector.groupColumns(),
                projector.groupRows(), placement);
        float x = (float) (geometry.anchorX() - pos.getX());
        float y = (float) (geometry.anchorY() - pos.getY());
        float z = (float) (geometry.anchorZ() - pos.getZ());
        int w = placement.width();
        int h = placement.height();
        if (projection.frame.width() != w || projection.frame.height() != h) {
            projection.frame = new ScreenPainter.Frame(0, 0, 0, Direction.SOUTH, w, h, 0);
        }
        projection.view = view;
        projection.settings = settings;
        projection.gameTime = gameTime;
        ProjectorRules.Content rules = projector.rules().content();
        projection.panel.anchor(x, y, z).size(w, h).angles(geometry.yaw(), placement.tilt())
                .facePlayer(placement.facePlayer()).colour(colour(rules.tone(), settings))
                .scanlines(placement.scanlines()).power(projector.shown(), gameTime)
                .highlighted(HologramClient.hovered(projector, geometry) || pressed(projector, gameTime));
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        current = projection;
        prepareCollector(buffers);
        double cx = camera.x - pos.getX();
        double cy = camera.y - pos.getY();
        double cz = camera.z - pos.getZ();
        long chunk = ChunkPos.asLong(pos);
        switch (placement.style()) {
            case PANEL, BUTTON -> Holograms.draw(pose, buffers, projection.panel, cx, cy, cz, chunk, time, this);
            case ITEM -> {
                Item item = rules.item().isPresent() ? rules.item().get() : ProjectionData.item(settings, view);
                if (item == null) {
                    projection.stack = ItemStack.EMPTY;
                } else if (!projection.stack.is(item)) {
                    projection.stack = new ItemStack(item);
                }
                long value = ProjectionData.itemValue(settings, view);
                if (value != projection.labelValue) {
                    projection.labelValue = value;
                    projection.label = Component.literal(AmountFormat.compact(value)).getVisualOrderText();
                }
                Holograms.drawItem(pose, buffers, projection.panel, projection.stack, cx, cy, cz, chunk, time,
                        labelPainter);
            }
            case CHART -> {
                // The chart's points may be the value's window; Lib draws it without a painter to sample in.
                sample(projection, view);
                if (rules.bars().isEmpty()) {
                    ProjectionData.chart(view, projection.chart);
                } else {
                    ProjectionData.chart(rules.bars(), projection.chart);
                }
                Holograms.drawChart(pose, buffers, projection.panel, projection.chart, cx, cy, cz, chunk, time);
            }
        }
        current = null;
    }

    /** Whether a button panel was pressed within the last {@link #PRESS_TICKS} ticks. */
    private static boolean pressed(HologramProjectorBlockEntity projector, long gameTime) {
        long at = projector.pressedAt();
        return at != Long.MIN_VALUE && gameTime >= at && gameTime - at < PRESS_TICKS;
    }

    /** The panel's colour: the display accent, or the tone a rule set (amber and red from the status palette). */
    private static int colour(int tone, DisplaySettings settings) {
        return switch (tone) {
            case ProjectorRules.TONE_TEAL -> ProjectorRules.TEAL;
            case ProjectorRules.TONE_AMBER -> StatusPalette.warn();
            case ProjectorRules.TONE_RED -> StatusPalette.bad();
            default -> settings.accentColour();
        };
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
            // Sampled here, past the distance and per-chunk cut-offs.
            sample(projection, view);
            ScreenPainter.submit(pose, target, font, projection.frame, view, projection.settings, time);
        }
    }

    /**
     * Records the value in the view's window once per tick, not once per frame. A history chart's points come from the
     * server's record only.
     */
    private static void sample(Projection projection, DisplayView view) {
        if (projection.sampledAt != projection.gameTime && projection.settings.source() != DisplaySourceKind.HISTORY) {
            projection.sampledAt = projection.gameTime;
            view.sample(projection.gameTime,
                    Math.max(1, projection.settings.windowSeconds() * 20 / DisplayView.SAMPLES));
        }
    }

    /** The value under a spinning render, centred in its strip. */
    private void paintLabel(PoseStack pose, MultiBufferSource buffers, float width, float height, float time) {
        Projection projection = current;
        SubmitNodeCollector target = collector;
        if (projection != null && target != null && projection.labelValue != Long.MIN_VALUE) {
            ScreenPainter.text(pose, target, font, projection.label, width / 2, height * 0.15F, height * 0.7F,
                    0xFF000000 | projection.panel.colour(), true, width);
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
