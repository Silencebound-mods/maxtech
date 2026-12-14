package dev.silencebound.maxtech.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.storage.shim.render.SubmitNodeCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/**
 * Stand-ins for the client in renderer tests, which run without a window: a font that measures every glyph as the
 * missing one, and a collector that writes custom geometry into a test's buffers and draws no text.
 */
final class TestRendering {
    private TestRendering() {
    }

    /** A font without glyphs: every character is as wide as the missing glyph, and nothing is drawn. */
    static Font font() {
        TextureManager textures = new TextureManager(ResourceManager.Empty.INSTANCE);
        return new Font(name -> new FontSet(textures, name), false) {
            @Override
            public int drawInBatch(FormattedCharSequence text, float x, float y, int colour, boolean shadow,
                    Matrix4f pose, MultiBufferSource buffers, Font.DisplayMode mode, int background, int light) {
                return 0;
            }
        };
    }

    /** A renderer context with only {@code font}; renderers that need more than the font cannot be made with it. */
    static BlockEntityRendererProvider.Context context(Font font) {
        return new BlockEntityRendererProvider.Context(null, null, null, null, null, font);
    }

    /** A collector writing custom geometry into {@code buffers}; text is skipped. */
    static SubmitNodeCollector collector(MultiBufferSource buffers) {
        return new SubmitNodeCollector() {
            @Override
            public void submitCustomGeometry(PoseStack pose, RenderType renderType, CustomGeometryRenderer renderer) {
                renderer.render(pose.last(), buffers.getBuffer(renderType));
            }

            @Override
            public void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow,
                    Font.DisplayMode mode, int light, int colour, int background, int outline) {
            }

            @Override
            public MultiBufferSource buffers() {
                return buffers;
            }
        };
    }
}
