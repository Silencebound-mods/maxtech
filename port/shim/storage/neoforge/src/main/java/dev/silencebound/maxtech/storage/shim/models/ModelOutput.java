package dev.silencebound.maxtech.storage.shim.models;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;

/**
 * Where a template writes its model: stands for 26.1's {@code BiConsumer<Identifier, ModelInstance>} model output.
 * {@link PortModelProvider} implements it over NeoForge 21.1's model providers.
 */
public interface ModelOutput {
    /** A new model file {@code id} ({@code block/...} or {@code item/...}); fails if {@code id} was written before. */
    ModelBuilder<?> model(ResourceLocation id);

    /** Gives {@code model} the render type {@code textures}' pixels call for. */
    void renderType(ModelBuilder<?> model, List<ResourceLocation> textures);
}
