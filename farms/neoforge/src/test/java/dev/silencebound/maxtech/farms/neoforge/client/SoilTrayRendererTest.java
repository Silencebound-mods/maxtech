package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.lib.testing.ModelFaces;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A soil tray's plant as {@link SoilTrayRenderer} places it, against the tray's model read from the generated
 * resources: a plant block at every size a crop or sapling takes, and a tree's trunk and crown over the whole cycle,
 * each drawn as a full block (vanilla's log and leaves are; crop and sapling models are crossed planes, which the full
 * block stands in for).
 */
class SoilTrayRendererTest {
    private static final float[] PLANT_SIZES = {0.36F, 0.5F, 0.6F, 0.8F, 0.9F};
    private static final float[] TREE_PROGRESS = {0.5F, 0.6F, 0.75F, 0.9F, 1F};

    private static List<Faces.Face> block(PoseStack pose, String key) {
        return TestAtlas.posed(TestAtlas.cube(key, key, 0, 0, 0, 1, 1, 1), pose.last(), key);
    }

    @Test
    void plantDoesNotFightTheTray() {
        List<Faces.Face> tray = ModelFaces.read(TestAtlas.generated(), "maxtech_farms:block/soil_tray").faces();
        for (float size : PLANT_SIZES) {
            PoseStack pose = new PoseStack();
            SoilTrayRenderer.placePlant(pose, size);
            TestAtlas.assertNoOverlapsBetween("plant " + size, block(pose, "plant"), tray);
        }
        for (float progress : TREE_PROGRESS) {
            PoseStack trunk = new PoseStack();
            SoilTrayRenderer.placeTrunk(trunk, progress);
            PoseStack crown = new PoseStack();
            SoilTrayRenderer.placeCrown(crown, progress);
            List<Faces.Face> tree = new ArrayList<>(block(trunk, "log"));
            tree.addAll(block(crown, "leaves"));
            TestAtlas.assertNoOverlapsBetween("tree " + progress, tree, tray);
            Faces.assertNoOverlaps("tree " + progress, tree, 1.0E-4);
        }
    }
}
