package dev.silencebound.maxtech.storage.shim.model;

import dev.silencebound.maxtech.storage.shim.render.Material;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * 26.1's {@code BlockStateModel}: the parts one block state draws at a position. On 1.21.1 meshing calls
 * {@link #collectParts} once per block from {@link PortBakedModel#getModelData}, on a meshing thread.
 */
public interface BlockStateModel {
    /** 26.1's {@code BakedQuad.FLAG_TRANSLUCENT}; 1.21.1 takes the layers from the parts. */
    int FLAG_TRANSLUCENT = 1;
    /** 26.1's {@code BakedQuad.FLAG_ANIMATED}; 1.21.1 animates sprites whatever the model says. */
    int FLAG_ANIMATED = 2;

    void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
            List<BlockStateModelPart> output);

    /** 26.1's mesh sharing key; 1.21.1 does not share meshes, so it is never asked. */
    default @Nullable Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state,
            RandomSource random) {
        return null;
    }

    Material.Baked particleMaterial();

    default Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return particleMaterial();
    }

    default int materialFlags() {
        return 0;
    }

    default int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return materialFlags();
    }
}
