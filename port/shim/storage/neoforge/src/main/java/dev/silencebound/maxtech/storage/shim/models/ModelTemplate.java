package dev.silencebound.maxtech.storage.shim.models;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

/** 26.1's {@code ModelTemplate}: writes a model file from a texture mapping and returns its id. */
public interface ModelTemplate {
    ResourceLocation create(ResourceLocation id, TextureMapping textures, ModelOutput output);

    default ResourceLocation create(Block block, TextureMapping textures, ModelOutput output) {
        return create(ModelLocationUtils.getModelLocation(block), textures, output);
    }
}
