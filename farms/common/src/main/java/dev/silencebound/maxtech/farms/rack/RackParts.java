package dev.silencebound.maxtech.farms.rack;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Which blocks join to which in the rack's look: block state reads only, on placing and neighbour updates. */
final class RackParts {
    private RackParts() {
    }

    /** Whether {@code state} is a tray, post or controller. */
    static boolean isRack(BlockState state) {
        return state.getBlock() instanceof SoilTrayBlock || state.getBlock() instanceof RackPostBlock
                || state.getBlock() instanceof SoilRackControllerBlock;
    }

    /** Whether {@code state} is a rack part, a catwalk or a ladder: what a catwalk's edge joins to. */
    static boolean isWalkway(BlockState state) {
        return isRack(state) || state.getBlock() instanceof RackCatwalkBlock
                || state.getBlock() instanceof RackLadderBlock;
    }

    /** Whether the block one step from {@code pos} towards {@code side} is a rack part. */
    static boolean rackAt(BlockGetter level, BlockPos pos, Direction side) {
        return isRack(level.getBlockState(pos.relative(side)));
    }

    /** Whether the block one step from {@code pos} towards {@code side} is a rack part, catwalk or ladder. */
    static boolean walkwayAt(BlockGetter level, BlockPos pos, Direction side) {
        return isWalkway(level.getBlockState(pos.relative(side)));
    }

    /** Corner bit: north-west. */
    static final int NORTH_WEST = 1;
    /** Corner bit: north-east. */
    static final int NORTH_EAST = 2;
    /** Corner bit: south-east. */
    static final int SOUTH_EAST = 4;
    /** Corner bit: south-west. */
    static final int SOUTH_WEST = 8;

    /**
     * The corners where the block at {@code pos} stands an upright of the rack's frame: none unless a rack part stands
     * towards {@code support} (above a tray, below a post), else every corner with an open side, so a rack's edges read
     * as a frame and its inside as plain shelves.
     */
    static int corners(BlockGetter level, BlockPos pos, Direction support) {
        if (!rackAt(level, pos, support)) {
            return 0;
        }
        boolean north = rackAt(level, pos, Direction.NORTH);
        boolean east = rackAt(level, pos, Direction.EAST);
        boolean south = rackAt(level, pos, Direction.SOUTH);
        boolean west = rackAt(level, pos, Direction.WEST);
        return (!north || !west ? NORTH_WEST : 0) | (!north || !east ? NORTH_EAST : 0)
                | (!south || !east ? SOUTH_EAST : 0) | (!south || !west ? SOUTH_WEST : 0);
    }
}
