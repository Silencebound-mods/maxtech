package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelLook;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.rack.RackHologramPanel;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.rack.RackPanel;
import dev.silencebound.maxtech.farms.rack.RackPanelLines;
import dev.silencebound.maxtech.farms.rack.RackPlots;
import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPainter;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPanel;
import dev.silencebound.maxtech.lib.api.client.hologram.Holograms;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Draws a rack's hologram (the soil rack's B5, the stall row's H2) from the panel its controller received: the summary
 * over the controller, a small Full or Idle marker over each plot that needs attention, and a panel for the plot under
 * the crosshair that replaces its marker. The summary stands over the side the settings name, as on the vats; the
 * markers and the plot panel turn to the player. The summary and the markers are lit as the settings say (always, or
 * while the player looks at the rack and a moment after, {@link PanelLook}), the plot panel while the player looks at
 * the plot and a moment after. Only plots that need attention get a marker, at most {@link #MAX_MARKERS} a frame.
 * Layouts are made again only when the panel changes (the summary once a second while plots run); a frame allocates
 * nothing. A kind says where its plots are, which lines its panels have and how high they stand. Client render thread
 * only.
 *
 * @param <B>
 *            the controller's block entity
 * @param <P>
 *            the kind's panel
 */
abstract class RackHologramRenderer<B extends BlockEntity, P extends RackHologramPanel>
        implements
            BlockEntityRenderer<B>,
            HologramPainter<RackHologramRenderer.Part<P>> {
    /** The most markers drawn for one rack in a frame. */
    static final int MAX_MARKERS = 32;
    static final long NO_POS = Long.MIN_VALUE;
    private static final float PANEL_FRONT = 0.1F;
    private static final float PANEL_RISE = 0.1F;
    private static final int PLOT_WIDTH_PIXELS = 84;
    private static final int MARKER_WIDTH_PIXELS = 38;
    private static final int AMBER = 0xE0A030;
    private static final int GREY = 0x9AA0A6;
    private static final ItemStack[] NO_ICONS = new ItemStack[0];

    protected final VatHologram hologram;
    private final Part<P> full = new Part<>();
    private final Part<P> idle = new Part<>();
    private boolean markersMade;

    RackHologramRenderer(BlockEntityRendererProvider.Context context) {
        this.hologram = new VatHologram(context.getFont());
    }

    /** One panel's content: its layout, the plot whose cycle fills its progress bar (-1 for none) and its icons. */
    static final class Part<P extends RackHologramPanel> {
        VatHologram.Layout layout = VatHologram.Layout.NONE;
        @Nullable
        P source;
        int plot = -1;
        ItemStack[] icons = NO_ICONS;
    }

    /** One rack's client state, kept in its controller's render data until the block is removed or unloaded. */
    static final class HologramView<P extends RackHologramPanel> {
        @Nullable
        P source;
        final PanelLook look = new PanelLook();
        final HologramPanel summaryPanel = new HologramPanel().colour(VatView.MINT).scanlines(true);
        final Part<P> summary = new Part<>();
        long summaryTick = Long.MIN_VALUE;
        int summarySeconds = Integer.MIN_VALUE;
        final HologramPanel plotPanel = new HologramPanel().colour(VatView.MINT).scanlines(true).highlighted(true)
                .facePlayer(true);
        final Part<P> plot = new Part<>();
        int plotIndex = -1;
        int plotLaidOut = -1;
        long plotSeen = Long.MIN_VALUE / 2;
        HologramPanel[] markers = new HologramPanel[0];
        /** Per plot, the side its panels stand on and face (null: they turn to the player), made with the panel. */
        @Nullable
        Direction[] facings = new Direction[0];
        float[] shifts = new float[0];
        long hitPos = NO_POS;
        int hitIndex = -1;
        boolean hitController;
        @Nullable
        AABB box;
    }

    // ---- what a kind says

    /** The controller's look: settings, front and the panel last received. */
    abstract RackLook<P> look(B controller);

    /** The plot {@code hit} belongs to (either half of a two-block plot), as {@link BlockPos#asLong}. */
    abstract long plotAt(Level level, BlockPos hit);

    /** The lines of the summary over the controller; {@code nextSeconds} is -1 while nothing runs. */
    abstract List<VatPanelLines.Line> summaryLines(P panel, int nextSeconds);

    /** Lays out plot {@code index}'s panel into {@code part}: its layout, and its icons if it has any. */
    abstract void layoutPlot(P panel, int index, Part<P> part, int widthPixels);

    /** Where a plot's panel stands above the plot's block, in blocks. */
    abstract float plotPanelRise();

    /** Where a plot's marker stands above the plot's block, in blocks. */
    abstract float markerRise();

    /**
     * The side of the plot at {@code pos} its panel and marker stand on and face, or null for panels that turn to the
     * player. Asked once when a panel arrives, not per frame.
     */
    @Nullable
    Direction plotFacing(Level level, long pos) {
        return null;
    }

    /**
     * How far along its side, towards the facing's counter-clockwise neighbour, a plot's panels stand off the middle of
     * the plot's block, in blocks: a wide plot centres them on its width. Asked once when a panel arrives.
     */
    float plotShift(Level level, long pos) {
        return 0F;
    }

    /** How far in front of a plot's side its panels stand when {@link #plotFacing} gives one, in blocks. */
    float plotFront() {
        return 0F;
    }

    /** The width of a plot's panel in font pixels. */
    int plotWidthPixels() {
        return PLOT_WIDTH_PIXELS;
    }

    /** Paints what a kind adds to {@code part}'s layout (icons); the pose is as for {@link #paint}. */
    void paintExtras(Part<P> part, PoseStack pose, MultiBufferSource buffers, float height) {
    }

    // ---- drawing

    // Identity says whether the controller received a new panel since the last frame.
    @Override
    @SuppressWarnings({"ReferenceEquality", "unchecked"})
    public void render(B controller, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight,
            int packedOverlay) {
        Level level = controller.getLevel();
        RackLook<P> look = look(controller);
        MachineDisplay display = look.display();
        if (level == null || !display.hologram()) {
            return;
        }
        P panel = look.shown();
        HologramView<P> view = look.renderData() instanceof HologramView<?> existing
                ? (HologramView<P>) existing
                : new HologramView<>();
        look.setRenderData(view);
        BlockPos pos = controller.getBlockPos();
        if (panel != view.source) {
            changed(view, panel, pos, level);
        }
        long gameTime = level.getGameTime();
        long controllerPos = pos.asLong();
        Minecraft minecraft = Minecraft.getInstance();
        long hitPos = minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? hit.getBlockPos().asLong()
                : NO_POS;
        if (hitPos != view.hitPos) {
            view.hitPos = hitPos;
            long plotPos = hitPos == NO_POS ? NO_POS : plotAt(level, BlockPos.of(hitPos));
            view.hitIndex = plotPos == NO_POS ? -1 : panel.plots().indexOf(plotPos);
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
        drawSummary(look, view, display, panel, pos, pose, buffers, cx, cy, cz, lit, gameTime, now);
        if (view.plotIndex >= 0) {
            drawPlot(view, panel, pos, pose, buffers, cx, cy, cz, plotShown, gameTime, now);
        }
        drawMarkers(view, panel, pose, buffers, cx, cy, cz, lit, plotShown ? view.plotIndex : -1, gameTime, now);
    }

    /** A new panel arrived: what was made from the last is dropped, and a panel is made for each marker. */
    private void changed(HologramView<P> view, P panel, BlockPos pos, Level level) {
        RackPlots plots = panel.plots();
        view.source = panel;
        view.box = null;
        view.summaryTick = Long.MIN_VALUE;
        view.summarySeconds = Integer.MIN_VALUE;
        view.plotLaidOut = -1;
        view.hitPos = NO_POS;
        if (view.plotIndex >= plots.count()) {
            view.plotIndex = -1;
        }
        if (view.markers.length != plots.count()) {
            view.markers = new HologramPanel[plots.count()];
        }
        makeMarkers();
        view.facings = new Direction[plots.count()];
        view.shifts = new float[plots.count()];
        for (int i = 0; i < plots.count(); i++) {
            view.facings[i] = plotFacing(level, plots.pos(i));
            view.shifts[i] = plotShift(level, plots.pos(i));
        }
        float width = MARKER_WIDTH_PIXELS * VatHologram.PIXEL;
        for (int i = 0; i < plots.count(); i++) {
            RackPanel.Marker marker = panel.marker(i);
            if (marker == RackPanel.Marker.NONE) {
                continue;
            }
            HologramPanel marked = view.markers[i];
            if (marked == null) {
                marked = new HologramPanel().scanlines(false);
                view.markers[i] = marked;
            }
            long at = plots.pos(i);
            marked.colour(marker == RackPanel.Marker.FULL ? AMBER : GREY);
            place(marked, view.facings[i], view.shifts[i], pos, at, markerRise());
            marked.size(width, (marker == RackPanel.Marker.FULL ? full : idle).layout.height());
        }
    }

    /**
     * Anchors {@code panel} {@code rise} blocks above the plot at {@code at}: over its middle turning to the player, or
     * {@link #plotFront} in front of its {@code facing} side and facing out, like a sign.
     */
    private void place(HologramPanel panel, @Nullable Direction facing, float shift, BlockPos controller, long at,
            float rise) {
        float x = BlockPos.getX(at) - controller.getX() + 0.5F;
        float y = BlockPos.getY(at) - controller.getY() + rise;
        float z = BlockPos.getZ(at) - controller.getZ() + 0.5F;
        if (facing == null) {
            panel.facePlayer(true).anchor(x, y, z);
            return;
        }
        float out = 0.5F + plotFront();
        Direction along = facing.getCounterClockWise();
        panel.facePlayer(false).angles(PanelSide.yaw(facing), 0F).anchor(
                x + facing.getStepX() * out + along.getStepX() * shift, y,
                z + facing.getStepZ() * out + along.getStepZ() * shift);
    }

    private void makeMarkers() {
        if (!markersMade) {
            markersMade = true;
            full.layout = hologram.layout(RackPanelLines.marker(RackPanel.Marker.FULL), MARKER_WIDTH_PIXELS);
            idle.layout = hologram.layout(RackPanelLines.marker(RackPanel.Marker.IDLE), MARKER_WIDTH_PIXELS);
        }
    }

    private void drawSummary(RackLook<P> look, HologramView<P> view, MachineDisplay display, P panel, BlockPos pos,
            PoseStack pose, MultiBufferSource buffers, double cx, double cy, double cz, boolean lit, long gameTime,
            float now) {
        if (view.summaryTick != gameTime) {
            view.summaryTick = gameTime;
            int ticks = panel.plots().nextHarvestTicks(gameTime);
            int seconds = ticks < 0 ? -1 : ticks / 20;
            if (seconds != view.summarySeconds || view.summary.layout == VatHologram.Layout.NONE) {
                view.summarySeconds = seconds;
                view.summary.layout = hologram.layout(summaryLines(panel, seconds));
            }
        }
        Direction side = display.side().facing(look.front());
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

    private void drawPlot(HologramView<P> view, P panel, BlockPos pos, PoseStack pose, MultiBufferSource buffers,
            double cx, double cy, double cz, boolean shown, long gameTime, float now) {
        int index = view.plotIndex;
        if (view.plotLaidOut != index) {
            view.plotLaidOut = index;
            view.plot.source = panel;
            view.plot.plot = index;
            view.plot.icons = NO_ICONS;
            layoutPlot(panel, index, view.plot, plotWidthPixels());
        }
        long at = panel.plots().pos(index);
        place(view.plotPanel, view.facings[index], view.shifts[index], pos, at, plotPanelRise());
        view.plotPanel.size(plotWidthPixels() * VatHologram.PIXEL, view.plot.layout.height()).power(shown, gameTime);
        Holograms.draw(pose, buffers, view.plotPanel, cx, cy, cz, chunkOf(at), now, this, view.plot);
    }

    private void drawMarkers(HologramView<P> view, P panel, PoseStack pose, MultiBufferSource buffers, double cx,
            double cy, double cz, boolean lit, int replaced, long gameTime, float now) {
        int drawn = 0;
        for (int i = 0; i < view.markers.length && drawn < MAX_MARKERS; i++) {
            HologramPanel marked = view.markers[i];
            RackPanel.Marker marker = panel.marker(i);
            if (marked == null || marker == RackPanel.Marker.NONE || i == replaced) {
                continue;
            }
            marked.power(lit, gameTime);
            if (Holograms.draw(pose, buffers, marked, cx, cy, cz, chunkOf(panel.plots().pos(i)), now, this,
                    marker == RackPanel.Marker.FULL ? full : idle)) {
                drawn++;
            }
        }
    }

    private static long chunkOf(long blockPos) {
        return ChunkPos.asLong(BlockPos.getX(blockPos) >> 4, BlockPos.getZ(blockPos) >> 4);
    }

    @Override
    public void paint(Part<P> part, PoseStack pose, MultiBufferSource buffers, float width, float height, float time) {
        float progress = 0F;
        P source = part.source;
        if (part.plot >= 0 && source != null) {
            long tick = (long) Math.floor(time);
            progress = source.plots().progress(part.plot, tick, time - tick);
        }
        hologram.paint(part.layout, progress, pose, buffers, height);
        paintExtras(part, pose, buffers, height);
    }

    // The box is kept while the panel is the one it was made for.
    @Override
    @SuppressWarnings({"ReferenceEquality", "unchecked"})
    public AABB getRenderBoundingBox(B controller) {
        P panel = look(controller).shown();
        HologramView<P> view = look(controller).renderData() instanceof HologramView<?> existing
                ? (HologramView<P>) existing
                : null;
        if (view != null && view.source == panel && view.box != null) {
            return view.box;
        }
        BlockPos pos = controller.getBlockPos();
        double reach = VatHologram.WIDTH / 2 + PANEL_FRONT;
        double minX = pos.getX() + 0.5 - reach;
        double minY = pos.getY();
        double minZ = pos.getZ() + 0.5 - reach;
        double maxX = pos.getX() + 0.5 + reach;
        double maxY = pos.getY() + 1 + PANEL_RISE + VatHologram.MAX_HEIGHT;
        double maxZ = pos.getZ() + 0.5 + reach;
        RackPlots plots = panel.plots();
        if (plots.count() > 0) {
            long low = plots.minCorner();
            long high = plots.maxCorner();
            minX = Math.min(minX, BlockPos.getX(low) - 0.5);
            minY = Math.min(minY, BlockPos.getY(low));
            minZ = Math.min(minZ, BlockPos.getZ(low) - 0.5);
            maxX = Math.max(maxX, BlockPos.getX(high) + 1.5);
            maxY = Math.max(maxY,
                    BlockPos.getY(high) + Math.max(markerRise(), plotPanelRise() + VatHologram.MAX_HEIGHT) + 0.5);
            maxZ = Math.max(maxZ, BlockPos.getZ(high) + 1.5);
        }
        AABB box = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        if (view != null && view.source == panel) {
            view.box = box;
        }
        return box;
    }
}
