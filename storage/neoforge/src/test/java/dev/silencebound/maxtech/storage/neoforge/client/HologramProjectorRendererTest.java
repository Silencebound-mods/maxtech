package dev.silencebound.maxtech.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.neoforge.testing.RecordingBuffers;
import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.client.ScreenPainter;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/**
 * What a hologram projector paints on its panel ({@link HologramProjectorRenderer#paint}): every mode a power reading
 * has, empty, part and full, on a small and a large panel. The panel itself is Lib's ({@code Holograms}); text is not
 * drawn here (the test font has no glyphs).
 */
class HologramProjectorRendererTest {
    @Test
    void panelDoesNotZFight() {
        HologramProjectorRenderer renderer = new HologramProjectorRenderer(TestRendering.context(TestRendering.font()));
        StringBuilder failures = new StringBuilder();
        for (DisplayMode mode : DisplayMode.values()) {
            if (!mode.drawnFor(DisplaySourceKind.POWER_STORED)) {
                continue;
            }
            for (long value : new long[]{0, 400, 1000}) {
                for (int[] size : new int[][]{{1, 1}, {4, 2}}) {
                    HologramProjectorRenderer.Projection projection = new HologramProjectorRenderer.Projection();
                    projection.frame = new ScreenPainter.Frame(0, 0, 0, Direction.SOUTH, size[0], size[1], 0);
                    DisplayView view = new DisplayView();
                    view.update(DisplayUpdate.ONLINE, value, 1000);
                    projection.view = view;
                    projection.settings = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_STORED)
                            .withMode(mode);
                    RecordingBuffers buffers = RecordingBuffers.withUvKeys();
                    renderer.paint(projection, new PoseStack(), buffers, size[0], size[1], 0F);
                    try {
                        Faces.assertNoOverlaps(mode + " " + value + " " + size[0] + "x" + size[1], buffers.faces(),
                                1.0E-4);
                    } catch (AssertionError e) {
                        failures.append(e.getMessage()).append('\n');
                    }
                }
            }
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.toString());
        }
    }
}
