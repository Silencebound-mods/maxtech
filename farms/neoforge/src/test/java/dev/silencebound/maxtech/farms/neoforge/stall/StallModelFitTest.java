package dev.silencebound.maxtech.farms.neoforge.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.neoforge.datagen.StallData;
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

    /** A model's box in blocks: width across, length along (the way it faces) and height. */
    record Size(String name, float width, float length, float height) {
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
        return new Size(name, max[0] - min[0], max[2] - min[2], max[1] - min[1]);
    }

    private static List<Size> vanilla() {
        List<Size> sizes = new ArrayList<>();
        sizes.add(measure("chicken", 1F, ChickenModel.createBodyLayer()));
        sizes.add(measure("rabbit", 1F, RabbitModel.createBodyLayer()));
        sizes.add(measure("pig", 1F, PigModel.createBodyLayer(CubeDeformation.NONE)));
        sizes.add(measure("sheep", 1F, SheepModel.createBodyLayer(), SheepFurModel.createFurLayer()));
        sizes.add(measure("cow", 1F, CowModel.createBodyLayer()));
        sizes.add(measure("mooshroom", 1F, CowModel.createBodyLayer()));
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
