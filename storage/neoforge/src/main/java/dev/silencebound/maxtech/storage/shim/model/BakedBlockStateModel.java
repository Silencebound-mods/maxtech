package dev.silencebound.maxtech.storage.shim.model;

import dev.silencebound.maxtech.storage.shim.render.Material;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jspecify.annotations.Nullable;

/**
 * A NeoForge 21.1 baked model (a datagen model, Lib's conduit model) as a 26.1-shaped {@link BlockStateModel}: one part
 * that asks the baked model for its quads with the block's model data.
 */
record BakedBlockStateModel(BakedModel baked) implements BlockStateModel {
    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
            List<BlockStateModelPart> output) {
        ModelData data = baked.getModelData(level, pos, state, level.getModelData(pos));
        output.add(new Part(baked, state, data, random));
    }

    @Override
    public Material.Baked particleMaterial() {
        return new Material.Baked(baked.getParticleIcon(), false);
    }

    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        ModelData data = baked.getModelData(level, pos, state, level.getModelData(pos));
        return new Material.Baked(baked.getParticleIcon(data), false);
    }

    private record Part(BakedModel baked, BlockState state, ModelData data, RandomSource random,
            int layers) implements BlockStateModelPart {
        Part(BakedModel baked, BlockState state, ModelData data, RandomSource random) {
            this(baked, state, data, random, Layers.mask(baked.getRenderTypes(state, random, data)));
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable Direction side) {
            return baked.getQuads(state, side, random, data, null);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable Direction side, int layer) {
            return (layers & 1 << layer) == 0
                    ? List.of()
                    : baked.getQuads(state, side, random, data, Layers.type(layer));
        }

        @Override
        public boolean useAmbientOcclusion() {
            return baked.useAmbientOcclusion();
        }

        @Override
        public Material.Baked particleMaterial() {
            return new Material.Baked(baked.getParticleIcon(data), false);
        }
    }
}
