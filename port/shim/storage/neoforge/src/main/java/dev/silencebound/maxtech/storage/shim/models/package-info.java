/**
 * Port shims (1.21.1): the part of 26.1's model datagen ({@code net.minecraft.client.data.models} and NeoForge's
 * {@code model.generators.template}) that Storage's model files use, with 26.1's names and shapes, written through
 * NeoForge 21.1's {@code BlockStateProvider} by {@link PortModelProvider}. Block states are written as 26.1 writes them
 * (variants and multipart); models are 1.21.1 model files with the render type their textures' pixels call for (as
 * Lib's ContentModelProvider override does); item model definitions become {@code models/item} files. Datagen only.
 */
@NullMarked
package dev.silencebound.maxtech.storage.shim.models;

import org.jspecify.annotations.NullMarked;
