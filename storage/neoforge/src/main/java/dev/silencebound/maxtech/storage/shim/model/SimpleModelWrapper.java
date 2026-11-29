package dev.silencebound.maxtech.storage.shim.model;

import dev.silencebound.maxtech.storage.shim.render.Material;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/** 26.1's {@code SimpleModelWrapper}: a part of fixed quads. Immutable; any thread. */
public record SimpleModelWrapper(QuadCollection quads, boolean useAmbientOcclusion,
        Material.Baked particleMaterial) implements BlockStateModelPart {
    @Override
    public List<BakedQuad> getQuads(@Nullable Direction side) {
        return quads.getQuads(side);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable Direction side, int layer) {
        return quads.getQuads(side, layer);
    }

    @Override
    public int layers() {
        return quads.layers();
    }
}
