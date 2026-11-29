// port-override: base=884bffe7d2960d72
package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.model.generators.ItemModelBuilder;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.client.model.generators.loaders.SeparateTransformsModelBuilder;

/**
 * The sampler's item: a thin graphite tablet with a glass pane and a screen (owner pick "simple tablet", graphite
 * frame, 2026-11), drawn as elements in every context except the inventory, where the flat 16x16 icon reads better.
 * <p>
 * 1.21.1 port: 26.1's display-context select is NeoForge 21.1's {@code separate_transforms} loader
 * ({@code item/sampler}: the tablet as base, the icon for the GUI). The glass is translucent through its texture's
 * alpha, as 1.21.1 draws items that are not blocks on the translucent item sheet. 26.1's first-person screen overlay (a
 * special model) is drawn by {@code SamplerScreenRenderer}, the item's custom renderer in first person.
 */
final class SamplerModels {
    // Texture 0 is 32x32 and its regions are given in the 16-unit uv space, as the model came out of the mockup.
    private static final float[] GLASS = {0, 0, 0.5F, 0.5F};
    private static final float[] FRAME_SIDE = {0.5F, 0, 1, 0.5F};
    private static final float[] FRAME_UP = {1, 0, 1.5F, 0.5F};
    private static final float[] FRAME_DOWN = {1.5F, 0, 2, 0.5F};
    private static final float[] SCREEN = {0, 1, 2, 2};

    private SamplerModels() {
    }

    static void generate(ItemModelProvider itemModels) {
        ItemModelBuilder tablet = itemModels.getBuilder(MaxtechFarms.id("item/sampler_tablet").toString())
                .texture("0", MaxtechFarms.id("item/sampler_model"))
                .texture("particle", MaxtechFarms.id("item/sampler"));
        box(tablet, 2.5F, 4.25F, 7.5F, 13.5F, 11.75F, 8.5F, GLASS, GLASS, GLASS);
        box(tablet, 2.5F, 4.25F, 7.3F, 13.5F, 5.05F, 8.7F, FRAME_SIDE, FRAME_UP, FRAME_DOWN);
        box(tablet, 2.5F, 10.95F, 7.3F, 13.5F, 11.75F, 8.7F, FRAME_SIDE, FRAME_UP, FRAME_DOWN);
        box(tablet, 2.5F, 5.05F, 7.3F, 3.3F, 10.95F, 8.7F, FRAME_SIDE, FRAME_UP, FRAME_DOWN);
        box(tablet, 12.7F, 5.05F, 7.3F, 13.5F, 10.95F, 8.7F, FRAME_SIDE, FRAME_UP, FRAME_DOWN);
        tablet.element().from(3.3F, 5.05F, 8.5F).to(12.7F, 10.95F, 8.55F).face(Direction.SOUTH).texture("#0")
                .uvs(SCREEN[0], SCREEN[1], SCREEN[2], SCREEN[3]).end().end();
        display(tablet, ItemDisplayContext.GUI, 18, -25, 0, 0, 0, 0, 0.945F);
        display(tablet, ItemDisplayContext.GROUND, 0, 0, 0, 0, 2, 0, 0.5F);
        display(tablet, ItemDisplayContext.FIXED, 0, 180, 0, 0, 0, 0, 0.7F);
        display(tablet, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, -15, 0, 0, -4.8F, 3, 3, 0.95F);
        display(tablet, ItemDisplayContext.FIRST_PERSON_LEFT_HAND, -15, 0, 0, 4.8F, 3, 3, 0.95F);
        display(tablet, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, -20, 0, 0, 0, 2, -3, 0.9F);
        display(tablet, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, -20, 0, 0, 0, 2, -3, 0.9F);

        ItemModelBuilder icon = itemModels.nested()
                .parent(new ModelFile.UncheckedModelFile(itemModels.mcLoc("item/generated")))
                .texture("layer0", MaxtechFarms.id("item/sampler"));
        itemModels.getBuilder(MaxtechFarms.id("item/sampler").toString())
                .customLoader(SeparateTransformsModelBuilder::begin)
                .base(itemModels.nested()
                        .parent(new ModelFile.UncheckedModelFile(MaxtechFarms.id("item/sampler_tablet"))))
                .perspective(ItemDisplayContext.GUI, icon);
    }

    private static void box(ItemModelBuilder builder, float x0, float y0, float z0, float x1, float y1, float z1,
            float[] side, float[] up, float[] down) {
        ModelBuilder.ElementBuilder e = builder.element().from(x0, y0, z0).to(x1, y1, z1);
        for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            e.face(d).texture("#0").uvs(side[0], side[1], side[2], side[3]).end();
        }
        e.face(Direction.UP).texture("#0").uvs(up[0], up[1], up[2], up[3]).end();
        e.face(Direction.DOWN).texture("#0").uvs(down[0], down[1], down[2], down[3]).end();
    }

    private static void display(ItemModelBuilder builder, ItemDisplayContext context, float rx, float ry, float rz,
            float tx, float ty, float tz, float scale) {
        builder.transforms().transform(context).rotation(rx, ry, rz).translation(tx, ty, tz).scale(scale).end();
    }
}
