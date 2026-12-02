package dev.silencebound.maxtech.storage.neoforge.datagen;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuPart;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuTier;
import dev.silencebound.maxtech.storage.shim.models.BlockModelGenerators;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.CustomLoaderBuilder;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.common.data.ExistingFileHelper;

/**
 * The block models of Storage's multiblocks on Lib's connected-texture model ({@code maxtech_lib:connected}), so their
 * outer edges are framed and their inner seams are not: the Recipe Library's core and shelf (recipe book PR 3) over
 * {@code block/library/<name>}, and the crafting CPU's cores and parts over {@code block/cpu/<name>}, each with its 15
 * edge masks. The block states (declared on the blocks) point at these; the items use them too. The controller's plates
 * use it as well ({@code ControllerModels}).
 */
final class ConnectedModels {
    private static final ResourceLocation CONNECTED = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "connected");

    private ConnectedModels() {
    }

    static void generate(BlockModelGenerators blockModels) {
        connected(blockModels, "recipe_library_core", "library/core");
        connected(blockModels, "recipe_library_shelf", "library/shelf");
        for (CpuTier tier : CpuTier.values()) {
            connected(blockModels, "crafting_cpu_tier_" + tier.level(), "cpu/core_tier_" + tier.level());
        }
        for (CpuPart part : CpuPart.values()) {
            connected(blockModels, "crafting_cpu_" + part.partName(), "cpu/" + part.partName());
        }
    }

    /** The connected model {@code block/<block>} over the sprites {@code block/<sprite>} and their 15 edge masks. */
    static void connected(BlockModelGenerators blockModels, String block, String sprite) {
        ModelBuilder<?> model = blockModels.modelOutput.model(MaxtechStorage.id("block/" + block));
        BlockModelBuilder builder = (BlockModelBuilder) model;
        ResourceLocation frames = MaxtechStorage.id("block/" + sprite);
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
