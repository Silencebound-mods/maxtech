package dev.silencebound.maxtech.storage.shim.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;

/** The part of 26.1's {@code BlockEntityRenderState} Storage's renderers read. Render thread. */
public class BlockEntityRenderState {
    public BlockPos blockPos = BlockPos.ZERO;
    public BlockState blockState = Blocks.AIR.defaultBlockState();
    public int lightCoords;
}
