package dev.silencebound.maxtech.storage.neoforge.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.neoforge.testing.RecordingBuffers;
import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.client.ScreenPainter;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/**
 * What a hologram projector paints on its panel ({@link HologramProjectorRenderer#paint}): the same sources, modes and
 * layout script as {@link DisplayPanelRendererTest}, empty, part and full, on a small and a large panel, checked with
 * Lib's {@code Faces} and, for graph lines, arcs and triangles, {@link PlaneQuads}. The panel itself is Lib's
 * ({@code Holograms}); text is not drawn here (the test font has no glyphs).
 */
class HologramProjectorRendererTest {
    @Test
    void panelDoesNotZFight() {
        HologramProjectorRenderer renderer = new HologramProjectorRenderer(TestRendering.context(TestRendering.font()));
        StringBuilder failures = new StringBuilder();
        int checked = 0;
        for (DisplaySettings settings : DisplayPanelRendererTest.settings()) {
            for (long value : new long[]{0, 400, 1000}) {
                for (int[] size : new int[][]{{1, 1}, {4, 2}}) {
                    String what = settings.source() + " " + settings.mode() + (settings.custom() ? " script" : "") + " "
                            + value + " " + size[0] + "x" + size[1];
                    RecordingBuffers buffers = RecordingBuffers.withUvKeys();
                    paint(renderer, settings, value, size, buffers);
                    try {
                        Faces.assertNoOverlaps(what, buffers.faces(), 1.0E-4);
                    } catch (AssertionError e) {
                        failures.append(e.getMessage()).append('\n');
                    }
                    PlaneQuads plane = new PlaneQuads();
                    paint(renderer, settings, value, size, plane);
                    checked += plane.quads().size();
                    for (String overlap : plane.overlaps()) {
                        failures.append(what).append(": ").append(overlap).append('\n');
                    }
                }
            }
        }
        assertTrue(checked > 0, "nothing was drawn");
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.toString());
        }
    }

    private static void paint(HologramProjectorRenderer renderer, DisplaySettings settings, long value, int[] size,
            MultiBufferSource buffers) {
        HologramProjectorRenderer.Projection projection = new HologramProjectorRenderer.Projection();
        projection.frame = new ScreenPainter.Frame(0, 0, 0, Direction.SOUTH, size[0], size[1], 0);
        projection.view = DisplayPanelRendererTest.view(value);
        projection.settings = settings;
        projection.sampledAt = 0;
        renderer.paint(projection, new PoseStack(), buffers, size[0], size[1], 0F);
    }
}
