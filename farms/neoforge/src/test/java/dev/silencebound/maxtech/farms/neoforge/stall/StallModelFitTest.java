package dev.silencebound.maxtech.farms.neoforge.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.silencebound.maxtech.farms.neoforge.datagen.StallData;
import dev.silencebound.maxtech.farms.stall.StallBounds;
import dev.silencebound.maxtech.farms.stall.StallLook;
import dev.silencebound.maxtech.farms.stall.StallSize;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.model.ArmadilloModel;
import net.minecraft.client.model.CamelModel;
import net.minecraft.client.model.ChickenModel;
import net.minecraft.client.model.CowModel;
import net.minecraft.client.model.FoxModel;
import net.minecraft.client.model.GoatModel;
import net.minecraft.client.model.HorseModel;
import net.minecraft.client.model.LlamaModel;
import net.minecraft.client.model.PandaModel;
import net.minecraft.client.model.PigModel;
import net.minecraft.client.model.PolarBearModel;
import net.minecraft.client.model.RabbitModel;
import net.minecraft.client.model.SheepFurModel;
import net.minecraft.client.model.SheepModel;
import net.minecraft.client.model.SnifferModel;
import net.minecraft.client.model.TurtleModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * The real vanilla animal models against the stall's room (FM6 item 3e): each model is baked from its own layer
 * definition (no renderer or window needed) and every cube's corners are measured in blocks as the renderer draws them
 * (mirrored, scaled by the renderer's own entity scale), in the pose the model rests in. A model is drawn at its own
 * size in the smallest stall it fits ({@link StallSize}).
 */
class StallModelFitTest {
    private static final float RENDER_RAISE = 1.501F;

    /** A model's box in blocks: width across, length along (the way it faces) and height, and its bounds. */
    record Size(String name, float width, float length, float height, float minX, float maxX, float minZ, float maxZ) {
        @Nullable
        StallSize smallest() {
            return StallSize.smallestFor(width, length, height);
        }
    }

    /** Parts a stall's adult, unsaddled animal does not draw: baby parts, saddles and reins, chest boxes. */
    private static boolean hidden(String path) {
        return path.contains("baby") || path.contains("saddle") || path.contains("chest");
    }

    private static Size measure(String name, float entityScale, LayerDefinition... layers) {
        float[] min = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        float[] max = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (LayerDefinition layer : layers) {
            ModelPart root = layer.bakeRoot();
            PoseStack pose = new PoseStack();
            root.visit(pose, (last, path, index, cube) -> {
                if (hidden(path)) {
                    return;
                }
                float[] xs = {cube.minX, cube.maxX};
                float[] ys = {cube.minY, cube.maxY};
                float[] zs = {cube.minZ, cube.maxZ};
                Vector3f corner = new Vector3f();
                for (float x : xs) {
                    for (float y : ys) {
                        for (float z : zs) {
                            last.pose().transformPosition(x / 16F, y / 16F, z / 16F, corner);
                            // The renderer mirrors x and y and lifts the model by 1.501 blocks.
                            float[] at = {-corner.x * entityScale, (RENDER_RAISE - corner.y) * entityScale,
                                    corner.z * entityScale};
                            for (int axis = 0; axis < 3; axis++) {
                                min[axis] = Math.min(min[axis], at[axis]);
                                max[axis] = Math.max(max[axis], at[axis]);
                            }
                        }
                    }
                }
            });
        }
        return size(name, min, max);
    }

    private static Size size(String name, float[] min, float[] max) {
        return new Size(name, max[0] - min[0], max[2] - min[2], max[1] - min[1], min[0], max[0], min[2], max[2]);
    }

    private static void include(float[] min, float[] max, float entityScale, Vector3f corner) {
        // The renderer mirrors x and y and lifts the model by 1.501 blocks.
        float[] at = {-corner.x * entityScale, (RENDER_RAISE - corner.y) * entityScale, corner.z * entityScale};
        for (int axis = 0; axis < 3; axis++) {
            min[axis] = Math.min(min[axis], at[axis]);
            max[axis] = Math.max(max[axis], at[axis]);
        }
    }

    /**
     * The mooshroom: the cow's model and the three mushrooms its layer draws (two on the back, one on the head), each
     * the part of a cross model that shows (the lower half of a block: the mushroom texture covers its pixel rows 8 to
     * 15), placed as {@code MushroomCowMushroomLayer} places them.
     */
    private static Size mooshroom(boolean mushrooms) {
        float[] min = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        float[] max = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        ModelPart root = CowModel.createBodyLayer().bakeRoot();
        root.visit(new PoseStack(), (last, path, index, cube) -> {
            Vector3f corner = new Vector3f();
            for (float x : new float[]{cube.minX, cube.maxX}) {
                for (float y : new float[]{cube.minY, cube.maxY}) {
                    for (float z : new float[]{cube.minZ, cube.maxZ}) {
                        last.pose().transformPosition(x / 16F, y / 16F, z / 16F, corner);
                        include(min, max, 1F, corner);
                    }
                }
            }
        });
        for (int mushroom = 0; mushrooms && mushroom < 3; mushroom++) {
            PoseStack pose = new PoseStack();
            switch (mushroom) {
                case 0 -> {
                    pose.translate(0.2F, -0.35F, 0.5F);
                    pose.mulPose(Axis.YP.rotationDegrees(-48F));
                }
                case 1 -> {
                    pose.translate(0.2F, -0.35F, 0.5F);
                    pose.mulPose(Axis.YP.rotationDegrees(42F));
                    pose.translate(0.1F, 0F, -0.6F);
                    pose.mulPose(Axis.YP.rotationDegrees(-48F));
                }
                default -> {
                    root.getChild("head").translateAndRotate(pose);
                    pose.translate(0F, -0.7F, -0.2F);
                    pose.mulPose(Axis.YP.rotationDegrees(-78F));
                }
            }
            pose.scale(-1F, -1F, 1F);
            pose.translate(-0.5F, -0.5F, -0.5F);
            Vector3f corner = new Vector3f();
            for (float x : new float[]{0F, 1F}) {
                for (float y : new float[]{0F, 0.5F}) {
                    for (float z : new float[]{0F, 1F}) {
                        pose.last().pose().transformPosition(x, y, z, corner);
                        include(min, max, 1F, corner);
                    }
                }
            }
        }
        return size("mooshroom", min, max);
    }

    private static List<Size> vanilla() {
        List<Size> sizes = new ArrayList<>();
        sizes.add(measure("chicken", 1F, ChickenModel.createBodyLayer()));
        sizes.add(measure("rabbit", 1F, RabbitModel.createBodyLayer()));
        sizes.add(measure("pig", 1F, PigModel.createBodyLayer(CubeDeformation.NONE)));
        sizes.add(measure("sheep", 1F, SheepModel.createBodyLayer(), SheepFurModel.createFurLayer()));
        sizes.add(measure("cow", 1F, CowModel.createBodyLayer()));
        // Fitted by its body alone: the mushrooms may touch the roof panel (owner 2026-12-11).
        sizes.add(mooshroom(!StallBounds.ignoreLayers(EntityType.MOOSHROOM)));
        sizes.add(measure("goat", 1F, GoatModel.createBodyLayer()));
        sizes.add(measure("horse", 1.1F,
                LayerDefinition.create(HorseModel.createBodyMesh(CubeDeformation.NONE), 64, 64)));
        sizes.add(measure("llama", 1F, LlamaModel.createBodyLayer(CubeDeformation.NONE)));
        sizes.add(measure("camel", 1F, CamelModel.createBodyLayer()));
        sizes.add(measure("polar_bear", 1.2F, PolarBearModel.createBodyLayer()));
        sizes.add(measure("panda", 1F, PandaModel.createBodyLayer()));
        sizes.add(measure("sniffer", 1F, SnifferModel.createBodyLayer()));
        sizes.add(measure("turtle", 1F, TurtleModel.createBodyLayer()));
        sizes.add(measure("fox", 1F, FoxModel.createBodyLayer()));
        sizes.add(measure("armadillo", 1F, ArmadilloModel.createBodyLayer()));
        return sizes;
    }

    /** The vanilla animals the data generator tags as needing the big stall, by entity id path. */
    private static final Set<String> BIG = names(StallData.BIG_ANIMALS);
    /** The vanilla animals tagged as fitting no stall. */
    private static final Set<String> NONE = names(StallData.NO_STALL_ANIMALS);

    private static Set<String> names(List<EntityType<?>> types) {
        Set<String> names = new HashSet<>();
        for (EntityType<?> type : types) {
            names.add(BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath());
        }
        return names;
    }

    @Test
    void everyMeasuredAnimalIsInTheStallItFitsAtItsOwnSize() {
        for (Size size : vanilla()) {
            StallSize smallest = size.smallest();
            if (NONE.contains(size.name())) {
                assertNull(smallest, "fits no stall, so it is tagged none: " + size);
            } else if (BIG.contains(size.name())) {
                assertEquals(StallSize.BIG, smallest, "needs the big stall: " + size);
            } else {
                assertEquals(StallSize.NORMAL, smallest, "fits the normal stall: " + size);
            }
        }
    }

    @Test
    void theBigStallHoldsEveryTaggedBigAnimalAndTheNormalOneNone() {
        int big = 0;
        for (Size size : vanilla()) {
            if (BIG.contains(size.name())) {
                big++;
                assertTrue(StallSize.BIG.fits(size.width(), size.length(), size.height()), size.toString());
                assertFalse(StallSize.NORMAL.fits(size.width(), size.length(), size.height()), size.toString());
            }
        }
        assertTrue(big >= 3, "the horse, the camel and the llama are measured");
    }

    @Test
    void everyAnimalIsCentredInItsStall() {
        for (Size size : vanilla()) {
            StallSize stall = size.smallest();
            if (stall == null) {
                continue;
            }
            float[] along = StallLook.alongStall(stall, size.minZ(), size.maxZ());
            float[] across = StallLook.acrossStall(stall, size.minX(), size.maxX());
            // Dead centre, except an animal so long that centred its head would reach the gate's rail: then its head
            // stands just behind the rail.
            float middle = (along[0] + along[1]) / 2F;
            if (stall.length() / 2F - size.length() / 2F >= StallLook.FRONT / 16F) {
                assertEquals(stall.length() / 2F, middle, 0.01, "centred along the stall: " + size);
            } else {
                assertEquals(StallLook.FRONT / 16F, along[0], 0.01, "head just behind the rail: " + size);
            }
            assertEquals(stall.width() / 2F, (across[0] + across[1]) / 2F, 0.02, "centred across: " + size);
            assertTrue(along[0] * 16F >= StallLook.FRONT - 0.01F, "head behind the gate: " + size);
            assertTrue(along[1] <= stall.length() + 0.001F, "rump inside the back wall: " + size);
            assertTrue(across[0] >= -0.001F && across[1] <= stall.width() + 0.001F, "inside the walls: " + size);
        }
    }

    @Test
    void theMooshroomFitsLikeACowByItsBodyAlone() {
        assertTrue(StallBounds.ignoreLayers(EntityType.MOOSHROOM), "its mushroom layer is left out of the bounds");
        assertFalse(StallBounds.ignoreLayers(EntityType.SHEEP), "a narrow exception: the wool counts");
        assertEquals(StallSize.NORMAL, size("mooshroom").smallest(),
                "accepted by the normal stall: " + size("mooshroom"));
        Size cow = size("cow");
        assertEquals(cow.height(), size("mooshroom").height(), 1e-4, "the body is a cow's");
        Size withMushrooms = mooshroom(true);
        assertEquals(StallSize.BIG, withMushrooms.smallest(),
                "with the mushrooms it would need the big stall: " + withMushrooms);
    }

    private static Size size(String name) {
        for (Size size : vanilla()) {
            if (size.name().equals(name)) {
                return size;
            }
        }
        throw new AssertionError(name);
    }

    @Test
    void printsTheTable() {
        StringBuilder table = new StringBuilder("stall fit (blocks: width x length x height -> smallest stall)\n");
        for (Size size : vanilla()) {
            table.append(String.format("%-11s %.2f x %.2f x %.2f -> %s%n", size.name(), size.width(), size.length(),
                    size.height(), size.smallest()));
        }
        System.out.println(table);
        assertTrue(table.length() > 0);
    }
}
