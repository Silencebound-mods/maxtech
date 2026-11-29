/**
 * The part of 26.1's model datagen ({@code net.minecraft.client.data.models} and NeoForge's {@code
 * model.generators.template}) that Storage's model files use, with 26.1's names and shapes, written through NeoForge
 * 21.1's {@code BlockStateProvider} by {@link PortModelProvider}. Block states are written as 26.1 writes them
 * (variants and multipart); models are 1.21.1 model files with the render type their textures' pixels call for (as
 * Lib's ContentModelProvider override does); item model definitions become {@code models/item} files. Datagen only.
 * <p>
 * Internal: not api, and it may change or go away in any release. It exists so code written against Minecraft and
 * NeoForge 26.1 keeps its names on 1.21.1: each type here stands in for a 26.1 type of the same name and shape, and a
 * later move to 26.1 replaces it with the real one.
 * <p>
 * Licence: Storage's, LGPL-3.0-only.
 */
@NullMarked
package dev.silencebound.maxtech.storage.shim.models;

import org.jspecify.annotations.NullMarked;
