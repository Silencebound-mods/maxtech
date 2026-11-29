package dev.silencebound.maxtech.storage.shim.models;

import dev.silencebound.maxtech.lib.content.Content;
import dev.silencebound.maxtech.lib.neoforge.datagen.ContentModelProvider;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.client.model.generators.ModelProvider;

/**
 * 26.1's {@code ModelProvider.registerModels(BlockModelGenerators, ItemModelGenerators)} on Lib's 1.21.1 content model
 * provider: after the declared models, {@link #registerModels} writes the rest through the shim generators, whose block
 * states, model files and item models land in NeoForge 21.1's block state provider. Like 26.1's provider it fails on a
 * second block state for a block or a second model file with the same id.
 */
public abstract class PortModelProvider extends ContentModelProvider {
    protected PortModelProvider(PackOutput output, Content content) {
        super(output, content);
    }

    /** The models the declarations cannot express; 26.1's override point. */
    protected void registerModels(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
    }

    @Override
    protected final void registerMoreModels() {
        ModelOutput models = new ModelOutput() {
            @Override
            public ModelBuilder<?> model(ResourceLocation id) {
                ModelProvider<?> provider = id.getPath().startsWith("item/") ? itemModels() : models();
                if (provider.generatedModels.containsKey(id)) {
                    throw new IllegalStateException("Duplicate model definition for " + id);
                }
                return provider.getBuilder(id.toString());
            }

            @Override
            public void renderType(ModelBuilder<?> model, List<ResourceLocation> textures) {
                renderTypeOf(model, textures.toArray(new ResourceLocation[0]));
            }
        };
        ItemModelUtils.Output items = (item, plain) -> {
            ResourceLocation own = ModelLocationUtils.getModelLocation(item);
            if (!plain.model().equals(own)) {
                models.model(own).parent(new ModelFile.UncheckedModelFile(plain.model()));
            }
            itemModelWritten(item);
        };
        BlockModelGenerators blockModels = new BlockModelGenerators(state -> {
            Block block = state.block();
            if (registeredBlocks.containsKey(block)) {
                throw new IllegalStateException(
                        "Duplicate blockstate definition for " + BuiltInRegistries.BLOCK.getKey(block));
            }
            registeredBlocks.put(block, state::toJson);
        }, models, items);
        registerModels(blockModels, new ItemModelGenerators(models, items));
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // layered needs the builder's own type; any builder is one
    private void renderTypeOf(ModelBuilder<?> model, ResourceLocation[] textures) {
        layered((ModelBuilder) model, textures);
    }
}
