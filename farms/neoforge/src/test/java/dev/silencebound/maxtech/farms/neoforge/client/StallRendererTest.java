package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.stall.StallLook;
import dev.silencebound.maxtech.farms.stall.StallSize;
import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.lib.testing.ModelFaces;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * An animal as {@link StallRenderer} places it ({@link StallRenderer#placeAnimal}), as the box of its measured bounds,
 * against every block model of a north-facing stall (the unturned one; the other facings turn the same geometry), for
 * animals from a chicken's size to the largest that fit each stall (sizes off the pixel grid, so that only the planes
 * the renderer puts the animal on count; a real model may still touch a wall). The animal's model itself needs the
 * client.
 */
class StallRendererTest {
    /** Width, length and height in blocks of stand-in animals per stall size. */
    private static final float[][] NORMAL_ANIMALS = {{0.4F, 0.5F, 0.7F}, {0.9F, 1.3F, 1.4F}, {0.85F, 1.85F, 1.8F}};
    private static final float[][] BIG_ANIMALS = {{1.4F, 2.2F, 2F}, {1.85F, 2.85F, 2.8F}};

    @Test
    void animalDoesNotFightTheStall() {
        check(StallSize.NORMAL, NORMAL_ANIMALS);
        check(StallSize.BIG, BIG_ANIMALS);
    }

    private static void check(StallSize size, float[][] animals) {
        List<Faces.Face> stall = stall(size);
        for (float[] animal : animals) {
            float spotZ = StallLook.standZ(size, animal[1]);
            PoseStack pose = new PoseStack();
            StallRenderer.placeAnimal(pose, Direction.NORTH, size, spotZ, 0F, 0F, 0F);
            Vector3f a = pose.last().pose().transformPosition(-animal[0] / 2, 0, -animal[1] / 2, new Vector3f());
            Vector3f b = pose.last().pose().transformPosition(animal[0] / 2, animal[2], animal[1] / 2, new Vector3f());
            List<Faces.Face> box = new ArrayList<>(
                    TestAtlas.cube("animal", "animal", Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z),
                            Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z)));
            // It stands on the bedding: its lowest faces look into it and are never seen.
            box.removeIf(face -> face.facing() == Direction.DOWN);
            TestAtlas.assertNoOverlapsBetween(size + " stall with " + animal[0] + " x " + animal[1], box, stall);
        }
    }

    /** The stall's blocks as its blockstate places them facing north: depth along +z, the second column at -x. */
    private static List<Faces.Face> stall(StallSize size) {
        Path resources = TestAtlas.generated();
        List<Faces.Face> faces = new ArrayList<>();
        for (int side = 0; side < size.width(); side++) {
            for (int depth = 0; depth < size.length(); depth++) {
                for (int level = 0; level < size.height(); level++) {
                    String name = size == StallSize.NORMAL ? normal(depth, level) : big(side, depth, level);
                    PoseStack pose = new PoseStack();
                    pose.translate(-side, level, depth);
                    faces.addAll(TestAtlas.posed(ModelFaces.read(resources, "maxtech_farms:block/" + name).faces(),
                            pose.last(), name));
                }
            }
        }
        return faces;
    }

    private static String normal(int depth, int level) {
        return (depth == 0 ? "stall_" : "stall_back_") + (level == 0 ? "lower" : "roof");
    }

    private static String big(int side, int depth, int level) {
        String along = new String[]{"stall_", "stall_mid_", "stall_back_"}[depth];
        if (depth == 1 && level == 1) {
            return "stall_mid_mid";
        }
        String up = level == 0 ? "lower" : level == 1 ? "mid" : "roof";
        if (depth == 0 && level == 1) {
            along = "stall_front_";
        }
        return along + up + "_side" + side;
    }
}
