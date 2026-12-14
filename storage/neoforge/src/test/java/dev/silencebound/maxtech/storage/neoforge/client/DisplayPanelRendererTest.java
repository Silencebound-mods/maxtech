package dev.silencebound.maxtech.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.neoforge.testing.RecordingBuffers;
import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.shim.render.CameraRenderState;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/**
 * A display panel's picture as {@link DisplayPanelRenderer} draws it: every mode for a power reading, empty, part and
 * full, on a small and a wide wall, on every facing. Text is not drawn here (the test font has no glyphs).
 */
class DisplayPanelRendererTest {
    @Test
    void pictureDoesNotZFight() {
        DisplayPanelRenderer renderer = new DisplayPanelRenderer(TestRendering.context(TestRendering.font()));
        StringBuilder failures = new StringBuilder();
        for (DisplayMode mode : DisplayMode.values()) {
            for (long value : new long[]{0, 400, 1000}) {
                for (int[] wall : new int[][]{{1, 1}, {3, 2}}) {
                    for (Direction facing : Direction.values()) {
                        DisplayView view = new DisplayView();
                        view.update(DisplayUpdate.ONLINE, value, 1000);
                        DisplayPanelRenderer.State state = renderer.createRenderState();
                        state.view = view;
                        state.settings = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_STORED)
                                .withMode(mode);
                        state.facing = facing;
                        state.width = wall[0];
                        state.height = wall[1];
                        RecordingBuffers buffers = RecordingBuffers.withUvKeys();
                        renderer.submit(state, new PoseStack(), TestRendering.collector(buffers),
                                new CameraRenderState());
                        try {
                            Faces.assertNoOverlaps(mode + " " + value + " " + wall[0] + "x" + wall[1] + " " + facing,
                                    buffers.faces(), 1.0E-4);
                        } catch (AssertionError e) {
                            failures.append(e.getMessage()).append('\n');
                        }
                    }
                }
            }
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.toString());
        }
    }
}
