package dev.silencebound.maxtech.storage.neoforge.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.neoforge.testing.RecordingBuffers;
import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.storage.display.DisplayWalls;
import dev.silencebound.maxtech.storage.shim.render.CameraRenderState;
import dev.silencebound.maxtech.storage.smartlabel.LabelMode;
import dev.silencebound.maxtech.storage.smartlabel.LabelUpdate;
import dev.silencebound.maxtech.storage.smartlabel.SmartLabelBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/**
 * A smart label's picture as {@link SmartLabelRenderer} draws it, on every facing, against the plate's front: the fill
 * bar empty, part, nearly and quite full, and the machine and item modes (text only here: the test font has no glyphs,
 * and an item icon needs the client's models).
 */
class SmartLabelRendererTest {
    private static final long[] FILLS = {0, 1, 500, 950, 1000};

    @Test
    void pictureDoesNotZFight() {
        SmartLabelRenderer renderer = new SmartLabelRenderer(TestRendering.context(TestRendering.font()));
        for (Direction facing : Direction.values()) {
            for (long value : FILLS) {
                List<Faces.Face> faces = draw(renderer, facing, LabelMode.FILL, value);
                assertEquals(value == 0 ? 1 : 2, faces.size(), "bar quads at " + value);
                faces.add(plateFront(facing));
                Faces.assertNoOverlaps("fill " + value + " " + facing, faces, 1.0E-4);
            }
            for (LabelMode mode : new LabelMode[]{LabelMode.ITEM, LabelMode.MACHINE}) {
                List<Faces.Face> faces = draw(renderer, facing, mode, 3);
                faces.add(plateFront(facing));
                Faces.assertNoOverlaps(mode + " " + facing, faces, 1.0E-4);
            }
        }
    }

    private static List<Faces.Face> draw(SmartLabelRenderer renderer, Direction facing, LabelMode mode, long value) {
        SmartLabelRenderer.State state = renderer.createRenderState();
        state.facing = facing;
        state.mode = mode;
        state.status = LabelUpdate.SHOWN;
        state.detail = LabelUpdate.WORKING;
        state.value = value;
        state.max = 1000;
        RecordingBuffers buffers = RecordingBuffers.withUvKeys();
        renderer.submit(state, new PoseStack(), TestRendering.collector(buffers), new CameraRenderState());
        return new ArrayList<>(buffers.faces());
    }

    /** The plate's front face, as {@link SmartLabelBlock}'s shape puts the plate: against the back of its space. */
    private static Faces.Face plateFront(Direction facing) {
        double[] min = new double[3];
        double[] max = new double[3];
        span(min, max, DisplayWalls.right(facing).getAxis(), 8 - SmartLabelBlock.WIDTH / 2.0,
                8 + SmartLabelBlock.WIDTH / 2.0);
        span(min, max, DisplayWalls.up(facing).getAxis(), 8 - SmartLabelBlock.HEIGHT / 2.0,
                8 + SmartLabelBlock.HEIGHT / 2.0);
        boolean positive = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        span(min, max, facing.getAxis(), positive ? 0 : 16 - SmartLabelBlock.DEPTH,
                positive ? SmartLabelBlock.DEPTH : 16);
        return Faces.Face.ofBox("plate front", facing, min[0], min[1], min[2], max[0], max[1], max[2],
                "maxtech_storage:block/smart_label_front");
    }

    private static void span(double[] min, double[] max, Direction.Axis axis, double from, double to) {
        int index = switch (axis) {
            case X -> 0;
            case Y -> 1;
            case Z -> 2;
        };
        min[index] = from / 16;
        max[index] = to / 16;
    }
}
