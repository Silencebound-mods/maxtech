package dev.silencebound.maxtech.farms.rack;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A block that is part of a rack's plot (a soil tray's two halves, a stall's two halves): the zone tool paints the plot
 * behind whichever half the player's crosshair is on. Implemented by the kinds' plot blocks.
 */
public interface RackPlotBlock {
    /** The position of the plot's block entity for the block {@code state} at {@code pos}. */
    BlockPos plotPosOf(BlockState state, BlockPos pos);
}
