package dev.silencebound.maxtech.storage.display.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * Draws the settings screen's preview ({@link DisplayPreviewState}) into its picture with {@link ScreenPainter}, the
 * painter of the in-world faces, so the preview and the world agree. The face faces south, which puts its right on +x
 * and its up on +y, so the painter's own rotation is the identity. Storage's NeoForge client registers it. Client
 * render thread; vanilla rendering only.
 */
public final class DisplayPreviewRenderer extends PictureInPictureRenderer<DisplayPreviewState> {
    private @Nullable DisplayPreviewState drawn;

    public DisplayPreviewRenderer(MultiBufferSource.BufferSource bufferSource) {
        super(bufferSource);
    }

    @Override
    public Class<DisplayPreviewState> getRenderStateClass() {
        return DisplayPreviewState.class;
    }

    @Override
    protected boolean textureIsReadyToBlit(DisplayPreviewState state) {
        return state.equals(drawn);
    }

    @Override
    protected float getTranslateY(int height, int guiScale) {
        return height / 2.0F;
    }

    @Override
    protected void renderToTexture(DisplayPreviewState state, PoseStack pose) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.gameRenderer.getLighting().setupFor(Lighting.Entry.ITEMS_3D);
        // y up and z towards the viewer.
        pose.scale(1.0F, -1.0F, -1.0F);
        float width = (state.x1() - state.x0()) / state.scale();
        float height = (state.y1() - state.y0()) / state.scale();
        FeatureRenderDispatcher features = minecraft.gameRenderer.getFeatureRenderDispatcher();
        ScreenPainter.submit(
                pose, features.getSubmitNodeStorage(), minecraft.font, new ScreenPainter.Frame(-width / 2, -height / 2,
                        0, Direction.SOUTH, width, height, ScreenPainter.PANEL_BEZEL / 2),
                state.view(), state.settings(), (float) state.tick());
        features.renderAllFeatures();
        drawn = state;
    }

    @Override
    protected String getTextureLabel() {
        return "maxtech_storage display preview";
    }
}
