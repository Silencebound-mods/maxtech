package dev.silencebound.maxtech.storage.shim.model;

import dev.silencebound.maxtech.storage.shim.render.Material;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * 26.1's {@code BlockStateModelPart}: quads by culling side ({@code null} for the unculled ones). Port additions: the
 * quads of one chunk layer ({@link Layers}) and the mask of layers the part has quads in. Immutable once built; meshing
 * threads read it.
 */
public interface BlockStateModelPart {
    /** All of the part's quads on {@code side}, every layer. */
    List<BakedQuad> getQuads(@Nullable Direction side);

    /** The part's quads on {@code side} in chunk layer {@code layer} ({@link Layers}). */
    List<BakedQuad> getQuads(@Nullable Direction side, int layer);

    /** Bit {@code 1 << layer} for each chunk layer the part has quads in. */
    int layers();

    boolean useAmbientOcclusion();

    Material.Baked particleMaterial();
}
