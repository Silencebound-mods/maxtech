package dev.silencebound.maxtech.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.lib.testing.ModelFaces;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * The item a Crafter shows, as {@link CraftingDisplayRenderer} places it ({@link CraftingDisplayRenderer#place}), at
 * each quarter turn (the only turns where its faces lie on axis planes), against the Crafter's model facing north (the
 * unturned one) read from the generated resources. The item's own model needs the client, so the full cube its model
 * space spans stands in for it: a flat item model only takes up less of it.
 */
class CraftingDisplayRendererTest {
    @Test
    void itemDoesNotFightTheCrafter() {
        Path resources = Path.of("").toAbsolutePath().resolve("../../../common/src/generated/resources").normalize();
        List<Faces.Face> crafter = ModelFaces.read(resources, "maxtech_storage:block/crafter").faces();
        for (int quarter = 0; quarter < 4; quarter++) {
            PoseStack pose = new PoseStack();
            CraftingDisplayRenderer.place(pose, new Quaternionf().rotationY(quarter * 90F * Mth.DEG_TO_RAD));
            Vector3f a = pose.last().pose().transformPosition(-0.5F, -0.5F, -0.5F, new Vector3f());
            Vector3f b = pose.last().pose().transformPosition(0.5F, 0.5F, 0.5F, new Vector3f());
            List<Faces.Face> faces = new ArrayList<>(crafter);
            for (Direction side : Direction.values()) {
                faces.add(Faces.Face.ofBox("item " + side.getName(), side, Math.min(a.x, b.x), Math.min(a.y, b.y),
                        Math.min(a.z, b.z), Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z), "item"));
            }
            Faces.assertNoOverlaps("maxtech_storage:block/crafter", faces, 1.0E-4);
        }
    }
}
