package dev.silencebound.maxtech.storage.display.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.storage.shim.render.SubmitNodeCollector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;

/**
 * Draws the settings screen's preview ({@link DisplayPreviewState}) with {@link ScreenPainter}, the painter of the
 * in-world faces, so the preview and the world agree. The face faces south, which puts its right on +x and its up on
 * +y, so the painter's own rotation is the identity. Client render thread; vanilla rendering only.
 * <p>
 * {@link #draw} draws straight into the screen inside the state's bounds, as Lib's faces preview does;
 * {@code shim.DisplayPreviewClient} registers it with the gui shim's drawers.
 */
public final class DisplayPreviewRenderer {
    /** Depth of the face: above the screen's background, below tooltips, as GUI items are drawn. */
    private static final float DEPTH = 150.0F;

    /** Draws {@code state} into {@code graphics} at its place on screen, clipped to its bounds. */
    public void draw(GuiGraphics graphics, DisplayPreviewState state) {
        if (state.bounds() == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        graphics.flush();
        graphics.enableScissor(state.x0(), state.y0(), state.x1(), state.y1());
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate((state.x0() + state.x1()) / 2.0F, (state.y0() + state.y1()) / 2.0F, DEPTH);
        // The preview's scale, then y up and z towards the viewer.
        pose.scale(state.scale(), state.scale(), -state.scale());
        pose.scale(1.0F, -1.0F, -1.0F);
        Lighting.setupFor3DItems();
        float width = (state.x1() - state.x0()) / state.scale();
        float height = (state.y1() - state.y0()) / state.scale();
        MultiBufferSource.BufferSource buffers = graphics.bufferSource();
        ScreenPainter.submit(pose, SubmitNodeCollector.of(buffers, minecraft.font, true), minecraft.font,
                new ScreenPainter.Frame(-width / 2, -height / 2, 0, Direction.SOUTH, width, height,
                        ScreenPainter.PANEL_BEZEL / 2),
                state.view(), state.settings(), (float) state.tick());
        buffers.endBatch();
        pose.popPose();
        graphics.disableScissor();
    }
}
