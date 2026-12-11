package dev.silencebound.maxtech.lib.neoforge.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.silencebound.maxtech.lib.testing.Faces;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class RecordingBuffersTest {
    private static final double EPSILON = 1.0E-4;

    /** A box drawn the way a block entity renderer draws one: six quads, corners in vanilla's FaceInfo order. */
    private static void box(PoseStack pose, MultiBufferSource buffers, float min, float max, float u0, float u1) {
        VertexConsumer buffer = buffers.getBuffer(RenderType.solid());
        float[][][] sides = {{{min, min, max}, {min, min, min}, {max, min, min}, {max, min, max}}, // down
                {{min, max, min}, {min, max, max}, {max, max, max}, {max, max, min}}, // up
                {{max, max, min}, {max, min, min}, {min, min, min}, {min, max, min}}, // north
                {{min, max, max}, {min, min, max}, {max, min, max}, {max, max, max}}, // south
                {{min, max, min}, {min, min, min}, {min, min, max}, {min, max, max}}, // west
                {{max, max, max}, {max, min, max}, {max, min, min}, {max, max, min}}, // east
        };
        float[][] uvs = {{u0, 0}, {u0, 1}, {u1, 1}, {u1, 0}};
        for (float[][] side : sides) {
            for (int i = 0; i < 4; i++) {
                buffer.addVertex(pose.last(), side[i][0], side[i][1], side[i][2]).setColor(0xFFFFFFFF)
                        .setUv(uvs[i][0], uvs[i][1]).setOverlay(0).setLight(0xF000F0).setNormal(pose.last(), 0, 1, 0);
            }
        }
    }

    @Test
    void aDrawnBoxIsSixFaces() {
        RecordingBuffers buffers = new RecordingBuffers();
        PoseStack pose = new PoseStack();
        pose.translate(2, 0, 0);
        box(pose, buffers, 0, 1, 0, 0.5F);
        List<Faces.Face> faces = buffers.faces();
        assertEquals(6, faces.size());
        Set<Direction> facings = EnumSet.noneOf(Direction.class);
        for (Faces.Face face : faces) {
            facings.add(face.facing());
        }
        assertEquals(EnumSet.allOf(Direction.class), facings);
        Faces.Face east = faces.get(5);
        assertEquals(Direction.EAST, east.facing());
        assertEquals(3.0, east.depth(), EPSILON);
        assertEquals(0, buffers.ignored());
        Faces.assertNoOverlaps("renderer box", faces, EPSILON);
    }

    @Test
    void twoOverlappingBoxesFight() {
        RecordingBuffers buffers = new RecordingBuffers();
        PoseStack pose = new PoseStack();
        box(pose, buffers, 0, 1, 0, 0.5F);
        // Same outer planes on three sides (min corner shared), other sprite region: z-fights on down, north and west.
        box(pose, buffers, 0, 0.5F, 0.5F, 1);
        List<Faces.Overlap> found = Faces.overlaps(buffers.faces(), EPSILON);
        assertEquals(3, found.size(), found.toString());
        assertThrows(AssertionError.class, () -> Faces.assertNoOverlaps("renderer", buffers.faces(), EPSILON));
        // The same sprite region draws the same pixels: no fight.
        buffers.clear();
        box(pose, buffers, 0, 1, 0, 0.5F);
        box(pose, buffers, 0, 0.5F, 0, 0.5F);
        Faces.assertNoOverlaps("renderer", buffers.faces(), EPSILON);
    }

    @Test
    void rotatedQuadsAreIgnoredAndCounted() {
        RecordingBuffers buffers = new RecordingBuffers((u, v) -> u < 0.5F ? "a" : "b");
        PoseStack pose = new PoseStack();
        pose.mulPose(Axis.YP.rotationDegrees(30));
        box(pose, buffers, 0, 1, 0, 0.5F);
        // Down and up stay flat but are no longer rectangles on the axes; the other four are no longer flat.
        assertEquals(6, buffers.ignored());
        assertTrue(buffers.faces().isEmpty());
    }
}
