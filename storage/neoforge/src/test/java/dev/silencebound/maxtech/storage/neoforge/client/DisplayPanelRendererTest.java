package dev.silencebound.maxtech.storage.neoforge.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.neoforge.testing.RecordingBuffers;
import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.shim.render.CameraRenderState;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/**
 * A display panel's picture as {@link DisplayPanelRenderer} draws it: every source with every mode drawn for it, with a
 * full window of samples and history, a layout script with every widget, at several scanline positions, on a small and
 * a wide wall. Axis-aligned quads are checked on every facing with Lib's {@code Faces}; graph lines, arcs and triangles
 * on a wall facing north with {@link PlaneQuads}. Text is not drawn here (the test font has no glyphs).
 */
class DisplayPanelRendererTest {
    /** Every widget a layout script has but item icons, grids and tables (an item model needs the client). */
    static final String SCRIPT = """
            #script
            text Layout script{right}every widget
            row: big {count cobblestone} | eta {count cobblestone}
            row: sparkline {count cobblestone} | histogram {count cobblestone} {count iron_ingot}
            columns 3
              progress {count iron_ingot} 256
              bar {count redstone} 300
              ring {count diamond} 64
              gauge {count oak_planks} 512
              light {count diamond} 20 10
              stacked {count iron_ingot} {count redstone}
            ticker Cobblestone {count cobblestone}""";
    private static final float[] TIMES = {0F, 37F, 120F, 170F};
    private static final int[][] WALLS = {{1, 1}, {3, 2}};

    /** A view with a full window of samples ending at {@code value} out of 1000, and an hourly history. */
    static DisplayView view(long value) {
        DisplayView view = new DisplayView();
        for (int i = 0; i < DisplayView.SAMPLES; i++) {
            view.update(DisplayUpdate.ONLINE, (i * 137L) % 1000, 1000);
            view.sample(i, 1);
        }
        view.update(DisplayUpdate.ONLINE, value, 1000);
        LongArrayList history = new LongArrayList();
        for (int i = 0; i < 48; i++) {
            history.add((i * 211L) % 900);
        }
        view.history(history, 20 * 60);
        return view;
    }

    /** Every source's modes, then the layout script. */
    static List<DisplaySettings> settings() {
        List<DisplaySettings> all = new ArrayList<>();
        for (DisplaySourceKind source : DisplaySourceKind.values()) {
            for (DisplayMode mode : DisplayMode.values()) {
                if (mode.drawnFor(source)) {
                    all.add(DisplaySettings.DEFAULT.withSource(source).withMode(mode));
                }
            }
        }
        all.add(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_STORED).withTemplate(SCRIPT));
        return all;
    }

    @Test
    void pictureDoesNotZFight() {
        DisplayPanelRenderer renderer = new DisplayPanelRenderer(TestRendering.context(TestRendering.font()));
        StringBuilder failures = new StringBuilder();
        int checked = 0;
        for (DisplaySettings settings : settings()) {
            for (long value : new long[]{0, 400, 1000}) {
                for (int[] wall : WALLS) {
                    for (float time : TIMES) {
                        String what = settings.source() + " " + settings.mode() + (settings.custom() ? " script" : "")
                                + " " + value + " " + wall[0] + "x" + wall[1] + " t" + time;
                        for (Direction facing : Direction.values()) {
                            RecordingBuffers buffers = RecordingBuffers.withUvKeys();
                            draw(renderer, settings, value, wall, time, facing, buffers);
                            try {
                                Faces.assertNoOverlaps(what + " " + facing, buffers.faces(), 1.0E-4);
                            } catch (AssertionError e) {
                                failures.append(e.getMessage()).append('\n');
                            }
                        }
                        PlaneQuads plane = new PlaneQuads();
                        draw(renderer, settings, value, wall, time, Direction.NORTH, plane);
                        checked += plane.quads().size();
                        for (String overlap : plane.overlaps()) {
                            failures.append(what).append(": ").append(overlap).append('\n');
                        }
                    }
                }
            }
        }
        assertTrue(checked > 0, "nothing was drawn");
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.toString());
        }
    }

    private static void draw(DisplayPanelRenderer renderer, DisplaySettings settings, long value, int[] wall,
            float time, Direction facing, MultiBufferSource buffers) {
        DisplayPanelRenderer.State state = renderer.createRenderState();
        state.view = view(value);
        state.settings = settings;
        state.facing = facing;
        state.width = wall[0];
        state.height = wall[1];
        state.time = time;
        renderer.submit(state, new PoseStack(), TestRendering.collector(buffers), new CameraRenderState());
    }
}
