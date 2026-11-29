package dev.silencebound.maxtech.storage.shim.models;

import dev.silencebound.maxtech.storage.shim.render.Material;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * The part of 26.1's {@code BlockModelGenerators} that Storage's model files use: the three outputs, plain variants,
 * the facing turns and two of vanilla's block model families.
 */
public final class BlockModelGenerators {
    public static final VariantMutator X_ROT_90 = variant -> variant.withXRot(90);
    public static final VariantMutator X_ROT_180 = variant -> variant.withXRot(180);
    public static final VariantMutator X_ROT_270 = variant -> variant.withXRot(270);
    public static final VariantMutator Y_ROT_90 = variant -> variant.withYRot(90);
    public static final VariantMutator Y_ROT_180 = variant -> variant.withYRot(180);
    public static final VariantMutator Y_ROT_270 = variant -> variant.withYRot(270);
    private static final VariantMutator NOP = variant -> variant;
    private static final TextureSlot LAYER0 = TextureSlot.create("layer0");

    /** Turns a north-facing model to {@code facing} (all six), as 26.1's and vanilla's. */
    public static final PropertyDispatch<VariantMutator> ROTATION_FACING = PropertyDispatch
            .of(List.of(Map.entry("facing=down", X_ROT_90), Map.entry("facing=up", X_ROT_270),
                    Map.entry("facing=north", NOP), Map.entry("facing=south", Y_ROT_180),
                    Map.entry("facing=west", Y_ROT_270), Map.entry("facing=east", Y_ROT_90)));
    /** Turns a north-facing model to {@code facing} (the four horizontal ones). */
    public static final PropertyDispatch<VariantMutator> ROTATION_HORIZONTAL_FACING = PropertyDispatch
            .of(List.of(Map.entry("facing=east", Y_ROT_90), Map.entry("facing=north", NOP),
                    Map.entry("facing=south", Y_ROT_180), Map.entry("facing=west", Y_ROT_270)));
    /** Turns an up-facing model to {@code facing}, as vanilla's amethyst clusters. */
    private static final PropertyDispatch<VariantMutator> COLUMN_WITH_FACING = PropertyDispatch
            .of(List.of(Map.entry("facing=down", X_ROT_180), Map.entry("facing=east", X_ROT_90.then(Y_ROT_90)),
                    Map.entry("facing=north", X_ROT_90), Map.entry("facing=south", X_ROT_90.then(Y_ROT_180)),
                    Map.entry("facing=up", NOP), Map.entry("facing=west", X_ROT_90.then(Y_ROT_270))));

    public final Consumer<BlockStateGenerator> blockStateOutput;
    public final ModelOutput modelOutput;
    public final ItemModelUtils.Output itemModelOutput;

    public BlockModelGenerators(Consumer<BlockStateGenerator> blockStateOutput, ModelOutput modelOutput,
            ItemModelUtils.Output itemModelOutput) {
        this.blockStateOutput = blockStateOutput;
        this.modelOutput = modelOutput;
        this.itemModelOutput = itemModelOutput;
    }

    public static MultiVariant plainVariant(ResourceLocation model) {
        return new MultiVariant(List.of(new Variant(model)));
    }

    public static MultiVariantGenerator createSimpleBlock(Block block, MultiVariant variant) {
        return MultiVariantGenerator.dispatch(block, variant);
    }

    public static PropertyDispatch<MultiVariant> createBooleanModelDispatch(BooleanProperty property,
            MultiVariant whenTrue, MultiVariant whenFalse) {
        return PropertyDispatch.initial(property).generate(value -> value ? whenTrue : whenFalse);
    }

    /** Vanilla's amethyst cluster look: the block texture on a cross model, turned to the block's facing. */
    public void createAmethystCluster(Block block) {
        ResourceLocation texture = ModelLocationUtils.getModelLocation(block);
        ResourceLocation model = ModelTemplates.CROSS.create(block, TextureMapping.cross(new Material(texture)),
                modelOutput);
        blockStateOutput.accept(MultiVariantGenerator.dispatch(block, plainVariant(model)).with(COLUMN_WITH_FACING));
    }

    /** A flat item drawn from the block's texture ({@code block/<path>}). */
    public void registerSimpleFlatItemModel(Block block) {
        ResourceLocation item = ModelLocationUtils.getModelLocation(block.asItem());
        ResourceLocation model = ExtendedModelTemplateBuilder.builder()
                .parent(ResourceLocation.withDefaultNamespace("item/generated")).requiredTextureSlot(LAYER0).build()
                .create(item,
                        new TextureMapping().put(LAYER0, new Material(ModelLocationUtils.getModelLocation(block))),
                        modelOutput);
        itemModelOutput.accept(block.asItem(), ItemModelUtils.plainModel(model));
    }
}
