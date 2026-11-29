package dev.silencebound.maxtech.storage.shim.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FormattedCharSequence;

/**
 * The part of 26.1's {@code SubmitNodeCollector} that Storage's renderers and display painter submit into. 1.21.1 has
 * no submit pass: {@link #of} writes each submission straight into a buffer source, a block entity renderer's or the
 * level's main one. Render thread.
 */
public interface SubmitNodeCollector {
    /** 26.1's custom geometry callback: writes its vertices into the render type's buffer. */
    interface CustomGeometryRenderer {
        void render(PoseStack.Pose pose, VertexConsumer buffer);
    }

    void submitCustomGeometry(PoseStack pose, RenderType renderType, CustomGeometryRenderer renderer);

    void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow, Font.DisplayMode mode,
            int light, int colour, int background, int outline);

    /** Port addition: the buffers submissions land in (an item's model draws into them). */
    MultiBufferSource buffers();

    /**
     * A collector writing into {@code buffers} with {@code font}. With {@code flush}, each submission is drawn at once
     * ({@code buffers} must then be a buffer source), as a level stage overlay must; a block entity renderer's buffers
     * are drawn by vanilla.
     */
    static SubmitNodeCollector of(MultiBufferSource buffers, Font font, boolean flush) {
        return new SubmitNodeCollector() {
            @Override
            public void submitCustomGeometry(PoseStack pose, RenderType renderType, CustomGeometryRenderer renderer) {
                renderer.render(pose.last(), buffers.getBuffer(renderType));
                if (flush && buffers instanceof MultiBufferSource.BufferSource source) {
                    source.endBatch(renderType);
                }
            }

            @Override
            public void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow,
                    Font.DisplayMode mode, int light, int colour, int background, int outline) {
                font.drawInBatch(text, x, y, colour, shadow, pose.last().pose(), buffers, mode, background, light);
                if (flush && buffers instanceof MultiBufferSource.BufferSource source) {
                    source.endBatch();
                }
            }

            @Override
            public MultiBufferSource buffers() {
                return buffers;
            }
        };
    }
}
