package dev.silencebound.maxtech.storage.shim.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FormattedCharSequence;

/**
 * Port stand-in (compile gate, port/storage-errors.md): the shape of 26.1's {@code SubmitNodeCollector} that Storage's
 * common display painter ({@code ScreenPainter}) draws into. Nothing on 1.21.1 implements it yet: its only callers are
 * the block entity renderers of {@code neoforge/client}, which the 1.21.1 build leaves out until the rendering step,
 * so no code path reaches it. Client thread.
 */
public interface SubmitNodeCollector {
    /** 26.1's custom geometry callback: writes its vertices into the render type's buffer. */
    interface CustomGeometryRenderer {
        void render(PoseStack.Pose pose, VertexConsumer buffer);
    }

    void submitCustomGeometry(PoseStack pose, RenderType renderType, CustomGeometryRenderer renderer);

    void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow,
            Font.DisplayMode mode, int light, int colour, int background, int outline);
}
