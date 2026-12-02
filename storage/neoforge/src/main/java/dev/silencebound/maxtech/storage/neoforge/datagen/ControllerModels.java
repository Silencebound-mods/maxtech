package dev.silencebound.maxtech.storage.neoforge.datagen;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.shim.models.BlockModelGenerators;
import dev.silencebound.maxtech.storage.shim.models.ExtendedModelTemplateBuilder;
import dev.silencebound.maxtech.storage.shim.models.ItemModelUtils;
import dev.silencebound.maxtech.storage.shim.models.ModelLocationUtils;
import dev.silencebound.maxtech.storage.shim.models.TextureMapping;
import dev.silencebound.maxtech.storage.shim.models.TextureSlot;
import dev.silencebound.maxtech.storage.shim.render.Material;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

/**
 * The controller's models (M7R item 7). The block's is Lib's connected-texture model over the 16 plates
 * ({@code controller/face/plate} and {@code plate_<mask>}), the same for every state; in the world the client puts
 * {@code ControllerFaceModel} around it, which adds the glow plane per status and phase. The item's is a lone block's
 * face: the framed plate on the cube and the online glow plane on a cube 0.25 px smaller inside it, lit full-bright
 * with vanilla's per-element {@code light_emission}, so the grooves glow through the cut-outs.
 */
final class ControllerModels {
    private static final TextureSlot PLATE = TextureSlot.create("plate");
    private static final TextureSlot GLOW = TextureSlot.create("glow");
    /** The glow plane's distance behind the plate, in pixels; {@code ControllerFaceModel.GLOW_INSET}. */
    private static final float INSET = 0.25F;

    private ControllerModels() {
    }

    static void generate(BlockModelGenerators blockModels) {
        Block block = ControllerContent.CONTROLLER.get();
        ConnectedModels.connected(blockModels, "storage_controller", "controller/face/plate");
        blockModels.blockStateOutput.accept(BlockModelGenerators.createSimpleBlock(block,
                BlockModelGenerators.plainVariant(ModelLocationUtils.getModelLocation(block))));
        ResourceLocation plate = MaxtechStorage.id("block/controller/face/plate");
        ResourceLocation item = ExtendedModelTemplateBuilder.builder()
                .parent(ResourceLocation.withDefaultNamespace("block/block")).requiredTextureSlot(PLATE)
                .requiredTextureSlot(GLOW).requiredTextureSlot(TextureSlot.PARTICLE)
                .element(element -> element.from(0, 0, 0).to(16, 16, 16)
                        .allFaces((face, builder) -> builder.texture(PLATE).cullface(face)))
                .element(element -> element.from(INSET, INSET, INSET).to(16 - INSET, 16 - INSET, 16 - INSET)
                        .allFaces((face, builder) -> builder.texture(GLOW).cullface(face)).lightEmission(15))
                .build().create(ModelLocationUtils.getModelLocation(block, "_item"),
                        new TextureMapping().put(PLATE, new Material(plate))
                                .put(GLOW, new Material(MaxtechStorage.id("block/controller/face/glow_online_0")))
                                .put(TextureSlot.PARTICLE, new Material(plate)),
                        blockModels.modelOutput);
        blockModels.itemModelOutput.accept(block.asItem(), ItemModelUtils.plainModel(item));
    }
}
