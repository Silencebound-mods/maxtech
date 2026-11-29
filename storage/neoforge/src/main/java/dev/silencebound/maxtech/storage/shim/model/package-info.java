/**
 * Port shims (1.21.1): 26.1's block state model api ({@code BlockStateModel}, {@code DynamicBlockStateModel},
 * {@code BlockStateModelPart}, {@code QuadCollection}, {@code SimpleModelWrapper}) with 26.1's names and shapes, so
 * Storage's code-built models compile unchanged, and {@link PortBakedModel}, which draws such a model as a NeoForge
 * 21.1 baked model. A part keeps its quads by chunk layer (solid, cutout, translucent), picked from each quad's sprite
 * pixels as 26.1 picks them, because 1.21.1 meshing asks for one layer at a time.
 */
@NullMarked
package dev.silencebound.maxtech.storage.shim.model;

import org.jspecify.annotations.NullMarked;
