package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelLook;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.rack.RackPanel;
import dev.silencebound.maxtech.farms.rack.RackPanelLines;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPainter;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPanel;
import dev.silencebound.maxtech.lib.api.client.hologram.Holograms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jspecify.annotations.Nullable;

/**
 * Draws a soil rack's hologram (FM5 item 3d, mockup B5) from the panel its controller received ({@link RackPanel}): the
 * summary over the controller, a small Full or Idle marker over each plot that needs attention, and a panel for the
 * plot under the crosshair that replaces its marker. The summary stands over the side the settings name, as on the
 * vats; the markers and the plot panel turn to the player. The summary and the markers are lit as the settings say
 * (always, or while the player looks at the rack and a moment after, {@link PanelLook}), the plot panel while the
 * player looks at the plot and a moment after. Only plots that need attention get a marker, at most
 * {@link #MAX_MARKERS} a frame. Layouts are made again only when the panel changes (the summary once a second while
 * plots run); a frame allocates nothing. Client render thread only.
 */
final class RackRenderer
        implements
            BlockEntityRenderer<SoilRackControllerBlockEntity>,
            HologramPainter<RackRenderer.Part> {
    /** The most markers drawn for one rack in a frame. */
    static final int MAX_MARKERS = 32;
    private static final float PANEL_FRONT = 0.1F;
    private static final float PANEL_RISE = 0.1F;
    /** Where a plot's panel and marker stand above the tray's block: in the plant's cell. */
    private static final float PLOT_PANEL_RISE = 1.05F;
    private static final float MARKER_RISE = 1.15F;
    private static final int PLOT_WIDTH_PIXELS = 84;
    private static final int MARKER_WIDTH_PIXELS = 38;
    private static final int AMBER = 0xE0A030;
    private static final int GREY = 0x9AA0A6;
    private static final long NO_POS = Long.MIN_VALUE;

    private final VatHologram hologram;
    private final Part full = new Part();
    private final Part idle = new Part();
    private boolean markersMade;

    RackRenderer(BlockEntityRendererProvider.Context context) {
        this.hologram = new VatHologram(context.getFont());
    }

    /** One panel's content: its layout, and the plot whose cycle fills its progress bar (-1 for none). */
    static final class Part {
        VatHologram.Layout layout = VatHologram.Layout.NONE;
        RackPanel source = RackPanel.EMPTY;
        int plot = -1;
    }

    /** One rack's client state, kept in its controller's render data until the block is removed or unloaded. */
    static final class RackView {
        RackPanel source = RackPanel.EMPTY;
        final PanelLook look = new PanelLook();
        final HologramPanel summaryPanel = new HologramPanel().colour(VatView.MINT).scanlines(true);
        final Part summary = new Part();
        long summaryTick = Long.MIN_VALUE;
        int summarySeconds = Integer.MIN_VALUE;
        final HologramPanel plotPanel = new HologramPanel().colour(VatView.MINT).scanlines(true).highlighted(true)
                .facePlayer(true);
        final Part plot = new Part();
        int plotIndex = -1;
        int plotLaidOut = -1;
        long plotSeen = Long.MIN_VALUE / 2;
        HologramPanel[] markers = new HologramPanel[0];
        long hitPos = NO_POS;
        int hitIndex = -1;
        boolean hitController;
        @Nullable
        AABB box;
    }

    // Identity says whether the controller received a new panel since the last frame.
    @Override
    @SuppressWarnings("ReferenceEquality")
    public void render(SoilRackControllerBlockEntity rack, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        Level level = rack.getLevel();
        MachineDisplay display = rack.display();
        if (level == null || !display.hologram()) {
            return;
        }
        RackPanel panel = rack.shownPanel();
        RackView view = rack.look().renderData() instanceof RackView existing ? existing : new RackView();
        rack.look().setRenderData(view);
        BlockPos pos = rack.getBlockPos();
        if (panel != view.source) {
            changed(view, panel, pos);
        }
        long gameTime = level.getGameTime();
        long controllerPos = pos.asLong();
        Minecraft minecraft = Minecraft.getInstance();
        long hitPos = minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? hit.getBlockPos().asLong()
                : NO_POS;
        if (hitPos != view.hitPos) {
            view.hitPos = hitPos;
            // Either half of a unit is its plot, filed under the tray's position.
            long plotPos = hitPos == NO_POS
                    ? NO_POS
                    : SoilTrayBlock.plotPos(level.getBlockState(BlockPos.of(hitPos)), BlockPos.of(hitPos)).asLong();
            view.hitIndex = plotPos == NO_POS ? -1 : panel.indexOf(plotPos);
            view.hitController = hitPos == controllerPos;
        }
        boolean lit = view.look.lit(display, view.hitController || view.hitIndex >= 0, gameTime);
        if (view.hitIndex >= 0) {
            view.plotIndex = view.hitIndex;
            view.plotSeen = gameTime;
        }
        boolean plotShown = view.plotIndex >= 0 && gameTime - view.plotSeen <= PanelLook.GRACE_TICKS;
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        double cx = camera.x - pos.getX();
        double cy = camera.y - pos.getY();
        double cz = camera.z - pos.getZ();
        float now = gameTime + partialTick;
        drawSummary(rack, view, display, panel, pose, buffers, cx, cy, cz, lit, gameTime, now);
        if (view.plotIndex >= 0) {
            drawPlot(view, panel, pos, pose, buffers, cx, cy, cz, plotShown, gameTime, now);
        }
        drawMarkers(view, panel, pose, buffers, cx, cy, cz, lit, plotShown ? view.plotIndex : -1, gameTime, now);
    }

    /** A new panel arrived: what was made from the last is dropped, and a panel is made for each marker. */
    private void changed(RackView view, RackPanel panel, BlockPos pos) {
        view.source = panel;
        view.box = null;
        view.summaryTick = Long.MIN_VALUE;
        view.summarySeconds = Integer.MIN_VALUE;
        view.plotLaidOut = -1;
        view.hitPos = NO_POS;
        if (view.plotIndex >= panel.plotCount()) {
            view.plotIndex = -1;
        }
        if (view.markers.length != panel.plotCount()) {
            view.markers = new HologramPanel[panel.plotCount()];
        }
        makeMarkers();
        float width = MARKER_WIDTH_PIXELS * VatHologram.PIXEL;
        for (int i = 0; i < panel.plotCount(); i++) {
            RackPanel.Marker marker = panel.marker(i);
            if (marker == RackPanel.Marker.NONE) {
                continue;
            }
            HologramPanel marked = view.markers[i];
            if (marked == null) {
                marked = new HologramPanel().scanlines(false).facePlayer(true);
                view.markers[i] = marked;
            }
            long at = panel.pos(i);
            marked.colour(marker == RackPanel.Marker.FULL ? AMBER : GREY)
                    .anchor(BlockPos.getX(at) - pos.getX() + 0.5F, BlockPos.getY(at) - pos.getY() + MARKER_RISE,
                            BlockPos.getZ(at) - pos.getZ() + 0.5F)
                    .size(width, (marker == RackPanel.Marker.FULL ? full : idle).layout.height());
        }
    }

    private void makeMarkers() {
        if (!markersMade) {
            markersMade = true;
            full.layout = hologram.layout(RackPanelLines.marker(RackPanel.Marker.FULL), MARKER_WIDTH_PIXELS);
            idle.layout = hologram.layout(RackPanelLines.marker(RackPanel.Marker.IDLE), MARKER_WIDTH_PIXELS);
        }
    }

    private void drawSummary(SoilRackControllerBlockEntity rack, RackView view, MachineDisplay display, RackPanel panel,
            PoseStack pose, MultiBufferSource buffers, double cx, double cy, double cz, boolean lit, long gameTime,
            float now) {
        if (view.summaryTick != gameTime) {
            view.summaryTick = gameTime;
            int ticks = panel.nextHarvestTicks(gameTime);
            int seconds = ticks < 0 ? -1 : ticks / 20;
            if (seconds != view.summarySeconds || view.summary.layout == VatHologram.Layout.NONE) {
                view.summarySeconds = seconds;
                view.summary.layout = hologram.layout(RackPanelLines.summary(panel, seconds));
            }
        }
        BlockPos pos = rack.getBlockPos();
        Direction side = display.side().facing(rack.front());
        float y = 1F + PANEL_RISE;
        switch (side) {
            case EAST -> view.summaryPanel.anchor(1F + PANEL_FRONT, y, 0.5F);
            case NORTH -> view.summaryPanel.anchor(0.5F, y, -PANEL_FRONT);
            case WEST -> view.summaryPanel.anchor(-PANEL_FRONT, y, 0.5F);
            default -> view.summaryPanel.anchor(0.5F, y, 1F + PANEL_FRONT);
        }
        view.summaryPanel.size(VatHologram.WIDTH, view.summary.layout.height()).angles(PanelSide.yaw(side), 0F)
                .power(lit, gameTime);
        Holograms.draw(pose, buffers, view.summaryPanel, cx, cy, cz, ChunkPos.asLong(pos), now, this, view.summary);
    }

    private void drawPlot(RackView view, RackPanel panel, BlockPos pos, PoseStack pose, MultiBufferSource buffers,
            double cx, double cy, double cz, boolean shown, long gameTime, float now) {
        int index = view.plotIndex;
        if (view.plotLaidOut != index) {
            view.plotLaidOut = index;
            ResourceLocation id = panel.plant(index);
            Component name = id == null
                    ? Component.translatable(RackPanelLines.EMPTY_PLOT_KEY)
                    : BuiltInRegistries.BLOCK.get(id).getName();
            view.plot.source = panel;
            view.plot.plot = index;
            view.plot.layout = hologram.layout(RackPanelLines.plot(panel, index, name), PLOT_WIDTH_PIXELS);
        }
        long at = panel.pos(index);
        view.plotPanel
                .anchor(BlockPos.getX(at) - pos.getX() + 0.5F, BlockPos.getY(at) - pos.getY() + PLOT_PANEL_RISE,
                        BlockPos.getZ(at) - pos.getZ() + 0.5F)
                .size(PLOT_WIDTH_PIXELS * VatHologram.PIXEL, view.plot.layout.height()).power(shown, gameTime);
        Holograms.draw(pose, buffers, view.plotPanel, cx, cy, cz, chunkOf(at), now, this, view.plot);
    }

    private void drawMarkers(RackView view, RackPanel panel, PoseStack pose, MultiBufferSource buffers, double cx,
            double cy, double cz, boolean lit, int replaced, long gameTime, float now) {
        int drawn = 0;
        for (int i = 0; i < view.markers.length && drawn < MAX_MARKERS; i++) {
            HologramPanel marked = view.markers[i];
            RackPanel.Marker marker = panel.marker(i);
            if (marked == null || marker == RackPanel.Marker.NONE || i == replaced) {
                continue;
            }
            marked.power(lit, gameTime);
            if (Holograms.draw(pose, buffers, marked, cx, cy, cz, chunkOf(panel.pos(i)), now, this,
                    marker == RackPanel.Marker.FULL ? full : idle)) {
                drawn++;
            }
        }
    }

    private static long chunkOf(long blockPos) {
        return ChunkPos.asLong(BlockPos.getX(blockPos) >> 4, BlockPos.getZ(blockPos) >> 4);
    }

    @Override
    public void paint(Part part, PoseStack pose, MultiBufferSource buffers, float width, float height, float time) {
        float progress = 0F;
        if (part.plot >= 0) {
            long tick = (long) Math.floor(time);
            progress = part.source.progress(part.plot, tick, time - tick);
        }
        hologram.paint(part.layout, progress, pose, buffers, height);
    }

    // The box is kept while the panel is the one it was made for.
    @Override
    @SuppressWarnings("ReferenceEquality")
    public AABB getRenderBoundingBox(SoilRackControllerBlockEntity rack) {
        RackPanel panel = rack.shownPanel();
        RackView view = rack.look().renderData() instanceof RackView existing ? existing : null;
        if (view != null && view.source == panel && view.box != null) {
            return view.box;
        }
        BlockPos pos = rack.getBlockPos();
        double reach = VatHologram.WIDTH / 2 + PANEL_FRONT;
        double minX = pos.getX() + 0.5 - reach;
        double minY = pos.getY();
        double minZ = pos.getZ() + 0.5 - reach;
        double maxX = pos.getX() + 0.5 + reach;
        double maxY = pos.getY() + 1 + PANEL_RISE + VatHologram.MAX_HEIGHT;
        double maxZ = pos.getZ() + 0.5 + reach;
        if (panel.plotCount() > 0) {
            long low = panel.minCorner();
            long high = panel.maxCorner();
            minX = Math.min(minX, BlockPos.getX(low) - 0.5);
            minY = Math.min(minY, BlockPos.getY(low));
            minZ = Math.min(minZ, BlockPos.getZ(low) - 0.5);
            maxX = Math.max(maxX, BlockPos.getX(high) + 1.5);
            maxY = Math.max(maxY, BlockPos.getY(high) + MARKER_RISE + 0.5);
            maxZ = Math.max(maxZ, BlockPos.getZ(high) + 1.5);
        }
        AABB box = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        if (view != null && view.source == panel) {
            view.box = box;
        }
        return box;
    }

    /** Registers the renderer. Client only. */
    @EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
    static final class Setup {
        private Setup() {
        }

        @SubscribeEvent
        static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(SoilRackContent.CONTROLLER_ENTITY.get(), RackRenderer::new);
        }
    }
}
