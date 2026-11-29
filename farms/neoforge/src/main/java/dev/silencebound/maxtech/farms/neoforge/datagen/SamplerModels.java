package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.neoforge.client.SamplerScreenRenderer;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import java.util.List;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.model.ItemModelUtils;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.client.data.models.model.TextureMapping;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.properties.select.DisplayContext;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.model.generators.template.ExtendedModelTemplateBuilder;

/**
 * The sampler's item: a thin graphite tablet with a glass pane and a screen (owner pick "simple tablet", graphite
 * frame, 2026-11), drawn as elements in every context except the inventory, where the flat 16x16 icon reads better. The
 * glass is translucent through its texture's alpha: 26.1.2 has no render type to set on an item model, the item layer
 * takes the sprite's transparency.
 */
final class SamplerModels {
    private static final TextureSlot TEX = TextureSlot.create("0");
    // Texture 0 is 32x32 and its regions are given in the 16-unit uv space, as the model came out of the mockup.
    private static final float[] GLASS = {0, 0, 0.5F, 0.5F};
    private static final float[] FRAME_SIDE = {0.5F, 0, 1, 0.5F};
    private static final float[] FRAME_UP = {1, 0, 1.5F, 0.5F};
    private static final float[] FRAME_DOWN = {1.5F, 0, 2, 0.5F};
    private static final float[] SCREEN = {0, 1, 2, 2};

    private SamplerModels() {
    }

    static void generate(ItemModelGenerators itemModels) {
        ExtendedModelTemplateBuilder builder = ExtendedModelTemplateBuilder.builder().requiredTextureSlot(TEX)
                .requiredTextureSlot(TextureSlot.PARTICLE);
        builder.element(e -> box(e, 2.5F, 4.25F, 7.5F, 13.5F, 11.75F, 8.5F, GLASS, GLASS, GLASS));
        builder.element(e -> box(e, 2.5F, 4.25F, 7.3F, 13.5F, 5.05F, 8.7F, FRAME_SIDE, FRAME_UP, FRAME_DOWN));
        builder.element(e -> box(e, 2.5F, 10.95F, 7.3F, 13.5F, 11.75F, 8.7F, FRAME_SIDE, FRAME_UP, FRAME_DOWN));
        builder.element(e -> box(e, 2.5F, 5.05F, 7.3F, 3.3F, 10.95F, 8.7F, FRAME_SIDE, FRAME_UP, FRAME_DOWN));
        builder.element(e -> box(e, 12.7F, 5.05F, 7.3F, 13.5F, 10.95F, 8.7F, FRAME_SIDE, FRAME_UP, FRAME_DOWN));
        builder.element(e -> e.from(3.3F, 5.05F, 8.5F).to(12.7F, 10.95F, 8.55F).face(Direction.SOUTH,
                f -> f.texture(TEX).uvs(SCREEN[0], SCREEN[1], SCREEN[2], SCREEN[3])));
        display(builder, ItemDisplayContext.GUI, 18, -25, 0, 0, 0, 0, 0.945F);
        display(builder, ItemDisplayContext.GROUND, 0, 0, 0, 0, 2, 0, 0.5F);
        display(builder, ItemDisplayContext.FIXED, 0, 180, 0, 0, 0, 0, 0.7F);
        display(builder, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, -15, 0, 0, -4.8F, 3, 3, 0.95F);
        display(builder, ItemDisplayContext.FIRST_PERSON_LEFT_HAND, -15, 0, 0, 4.8F, 3, 3, 0.95F);
        display(builder, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, -20, 0, 0, 0, 2, -3, 0.9F);
        display(builder, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, -20, 0, 0, 0, 2, -3, 0.9F);

        Identifier tablet = MaxtechFarms.id("item/sampler_tablet");
        TextureMapping textures = new TextureMapping().put(TEX, new Material(MaxtechFarms.id("item/sampler_model")))
                .put(TextureSlot.PARTICLE, new Material(MaxtechFarms.id("item/sampler")));
        builder.build().create(tablet, textures, itemModels.modelOutput);

        var icon = ModelTemplates.FLAT_ITEM.create(MaxtechFarms.id("item/sampler"),
                TextureMapping.layer0(new Material(MaxtechFarms.id("item/sampler"))), itemModels.modelOutput);
        // In first person the screen overlay is drawn over the glass by a special model beside the tablet.
        ItemModel.Unbaked withScreen = ItemModelUtils.composite(ItemModelUtils.plainModel(tablet),
                ItemModelUtils.specialModel(tablet, SamplerScreenRenderer.model()));
        itemModels.itemModelOutput.accept(FarmsContent.SAMPLER.get(), ItemModelUtils.select(new DisplayContext(),
                ItemModelUtils.plainModel(tablet),
                ItemModelUtils.when(List.of(ItemDisplayContext.GUI), ItemModelUtils.plainModel(icon)),
                ItemModelUtils.when(
                        List.of(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, ItemDisplayContext.FIRST_PERSON_LEFT_HAND),
                        withScreen)));
    }

    private static void box(net.neoforged.neoforge.client.model.generators.template.ElementBuilder e, float x0,
            float y0, float z0, float x1, float y1, float z1, float[] side, float[] up, float[] down) {
        e.from(x0, y0, z0).to(x1, y1, z1);
        for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            e.face(d, f -> f.texture(TEX).uvs(side[0], side[1], side[2], side[3]));
        }
        e.face(Direction.UP, f -> f.texture(TEX).uvs(up[0], up[1], up[2], up[3]));
        e.face(Direction.DOWN, f -> f.texture(TEX).uvs(down[0], down[1], down[2], down[3]));
    }

    private static void display(ExtendedModelTemplateBuilder builder, ItemDisplayContext context, float rx, float ry,
            float rz, float tx, float ty, float tz, float scale) {
        builder.transform(context, t -> t.rotation(rx, ry, rz).translation(tx, ty, tz).scale(scale));
    }
}
