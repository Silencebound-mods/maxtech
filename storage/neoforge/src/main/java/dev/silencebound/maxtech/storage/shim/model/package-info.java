/**
 * 26.1's block state model api ({@code BlockStateModel}, {@code DynamicBlockStateModel}, {@code BlockStateModelPart},
 * {@code QuadCollection}, {@code SimpleModelWrapper}) with 26.1's names and shapes, so Storage's code-built models
 * compile unchanged, and {@link PortBakedModel}, which draws such a model as a NeoForge 21.1 baked model. A part keeps
 * its quads by chunk layer (solid, cutout, translucent), picked from each quad's sprite pixels as 26.1 picks them,
 * because 1.21.1 meshing asks for one layer at a time.
 * <p>
 * Internal: not api, and it may change or go away in any release. It exists so code written against Minecraft and
 * NeoForge 26.1 keeps its names on 1.21.1: each type here stands in for a 26.1 type of the same name and shape, and a
 * later move to 26.1 replaces it with the real one.
 * <p>
 * Licence: Storage's, LGPL-3.0-only.
 */
@NullMarked
package dev.silencebound.maxtech.storage.shim.model;

import org.jspecify.annotations.NullMarked;
