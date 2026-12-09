package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which blocks join to which in the rack's look: block state reads only, on placing, neighbour updates and the rack
 * events of {@link SoilRacks#blockChanged}. Cells in chunks that are not loaded read as empty and are never loaded.
 */
final class RackParts {
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private RackParts() {
    }

    /** Whether {@code state} is a tray or the controller. */
    static boolean isRack(BlockState state) {
        return state.getBlock() instanceof SoilTrayBlock || state.getBlock() instanceof SoilRackControllerBlock;
    }

    /** Whether {@code state} is a rack part, a catwalk or a ladder: what a catwalk's edge joins to. */
    static boolean isWalkway(BlockState state) {
        return isRack(state) || state.getBlock() instanceof RackCatwalkBlock
                || state.getBlock() instanceof RackLadderBlock;
    }

    /** Whether the block one step from {@code pos} towards {@code side} is a rack part, catwalk or ladder. */
    static boolean walkwayAt(BlockGetter level, BlockPos pos, Direction side) {
        return isWalkway(level.getBlockState(pos.relative(side)));
    }

    /** Whether a rack part stands at {@code pos}; false in a chunk that is not loaded. */
    static boolean rackAt(LevelAccessor level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                && isRack(level.getBlockState(pos));
    }

    /**
     * The look of the half at {@code pos} on {@code side}: joined to a rack part right beside it; else a beam over the
     * aisle when a rack part at the same height stands beyond an aisle of at most {@code aisle} cells (0 for a tray,
     * whose side only joins or stays open). A one-cell aisle gets its beam from the frame on its north or west side
     * only, so two beams never share a cell; a wider one gets one from each side. {@code scratch} is overwritten.
     */
    static TraySide side(LevelAccessor level, BlockPos pos, Direction side, int aisle,
            BlockPos.MutableBlockPos scratch) {
        scratch.setWithOffset(pos, side);
        if (rackAt(level, scratch)) {
            return TraySide.JOINED;
        }
        for (int gap = 1; gap <= aisle; gap++) {
            scratch.move(side);
            if (rackAt(level, scratch)) {
                boolean drawsNear = side == Direction.EAST || side == Direction.SOUTH || gap >= 2;
                return drawsNear ? TraySide.BEAM : TraySide.OPEN;
            }
        }
        return TraySide.OPEN;
    }

    /**
     * A rack part was placed or broken at {@code changed}: the frames whose look reads that cell beyond their direct
     * neighbours (those get {@code updateShape}) look again: the nearest rack part along each horizontal side within an
     * aisle's reach at the same height, the frame that draws a beam across the aisle. Only changed states are written,
     * to the clients without neighbour updates. Server thread.
     */
    static void refreshAround(LevelAccessor level, BlockPos changed) {
        int reach = FarmsServerConfig.cropsMaxAisleWidth() + 1;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Direction side : HORIZONTAL) {
            // A part right beside the cell updates its own shape; one across an aisle does not.
            for (int step = 1; step <= reach; step++) {
                at.set(changed.getX() + side.getStepX() * step, changed.getY(),
                        changed.getZ() + side.getStepZ() * step);
                if (rackAt(level, at)) {
                    if (step > 1) {
                        restate(level, at.immutable());
                    }
                    break;
                }
            }
        }
    }

    private static void restate(LevelAccessor level, BlockPos pos) {
        if (!rackAt(level, pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof SoilTrayBlock) {
            BlockState next = SoilTrayBlock.joined(state, level, pos);
            if (!next.equals(state)) {
                level.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }
}
