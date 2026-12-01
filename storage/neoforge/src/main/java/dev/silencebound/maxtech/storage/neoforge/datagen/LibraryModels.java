package dev.silencebound.maxtech.storage.neoforge.datagen;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.shim.models.BlockModelGenerators;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.CustomLoaderBuilder;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.common.data.ExistingFileHelper;

/**
 * The Recipe Library's block models (recipe book PR 3): Lib's connected-texture model ({@code maxtech_lib:connected})
 * over the core's and the shelf's frame sprites ({@code block/library/<name>} and its 15 edge masks), so a library's
 * outer edges are framed and its inner seams are not. The block states (declared on the blocks) point at these; the
 * items use them too.
 */
final class LibraryModels {
    private static final ResourceLocation CONNECTED = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "connected");

    private LibraryModels() {
    }

    static void generate(BlockModelGenerators blockModels) {
        connected(blockModels, "recipe_library_core", "core");
        connected(blockModels, "recipe_library_shelf", "shelf");
    }

    private static void connected(BlockModelGenerators blockModels, String block, String sprite) {
        ModelBuilder<?> model = blockModels.modelOutput.model(MaxtechStorage.id("block/" + block));
        BlockModelBuilder builder = (BlockModelBuilder) model;
        ResourceLocation frames = MaxtechStorage.id("block/library/" + sprite);
        builder.parent(new ModelFile.UncheckedModelFile(ResourceLocation.withDefaultNamespace("block/block")))
                .texture("particle", frames).texture("frames", frames)
                .customLoader((parent, files) -> new Connected(parent, files)).end();
    }

    /**
     * The loader entry, {@code "loader": "maxtech_lib:connected"}; the model's {@code frames} texture names the
     * sprites.
     */
    private static final class Connected extends CustomLoaderBuilder<BlockModelBuilder> {
        Connected(BlockModelBuilder parent, ExistingFileHelper files) {
            super(CONNECTED, parent, files, false);
        }
    }
}
