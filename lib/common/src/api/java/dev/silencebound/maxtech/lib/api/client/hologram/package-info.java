/**
 * Floating see-through panels in the world (holograms):
 * {@link dev.silencebound.maxtech.lib.api.client.hologram.HologramPanel} says where a panel floats and how it looks,
 * {@link dev.silencebound.maxtech.lib.api.client.hologram.Holograms} draws its translucent backdrop (glow, faint
 * scanlines, the power-up flicker) and hands the panel's plane to a
 * {@link dev.silencebound.maxtech.lib.api.client.hologram.HologramPainter} that draws the content. A mod's block entity
 * renderer keeps one panel per block entity and calls {@code Holograms.draw} each frame; Lib applies the client's view
 * distance ({@code holograms.viewDistance}) and the per-chunk cap ({@code holograms.maxPerChunk}).
 * <p>
 * Vanilla and Blaze3D only: position-colour quads with translucent blending, depth-tested (no x-ray) and without light
 * emission. Nothing here allocates per frame. Client render thread only: never load these classes on a dedicated
 * server.
 * <p>
 * Experimental (Lib 0.47.0) until a second mod projects content.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.client.hologram;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
