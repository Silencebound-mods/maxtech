package dev.silencebound.maxtech.storage.redstone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * Tells a device's neighbours that its redstone output changed without loading a chunk that is unloading. A device's
 * output can change as its network leaves while chunks unload or the server stops; a block update then would read the
 * unloading chunk and load it again (at server stop, forever). So it skips only the neighbours whose chunk is not
 * loaded, and everything while the server stops; a neighbour that is told still reads around itself as vanilla redstone
 * does, which may load a chunk for a tick in normal play. Server thread.
 */
public final class RedstoneUpdates {
    /** Vanilla's neighbour update order ({@code NeighborUpdater.UPDATE_ORDER}). */
    private static final Direction[] ORDER = {Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP,
            Direction.NORTH, Direction.SOUTH};

    private RedstoneUpdates() {
    }

    /**
     * Whether a block at {@code pos} may change and tell its neighbours at all: false while its own chunk is not loaded
     * (unloading) or the server is stopping.
     */
    public static boolean canUpdate(Level level, BlockPos pos) {
        return !level.isClientSide() && level.isLoaded(pos)
                && !(level instanceof ServerLevel server && !server.getServer().isRunning());
    }

    /** Whether every neighbour of {@code pos} is in a loaded chunk, so a vanilla block update reaches them all. */
    public static boolean neighboursLoaded(Level level, BlockPos pos) {
        for (Direction direction : ORDER) {
            if (!level.isLoaded(pos.relative(direction))) {
                return false;
            }
        }
        return true;
    }

    /**
     * A block update around {@code pos} from {@code block}: the vanilla one when every neighbour is loaded, otherwise
     * each loaded neighbour alone. A neighbour in a chunk that is not loaded misses it; nothing while
     * {@link #canUpdate} is false.
     */
    public static void tellNeighbours(Level level, BlockPos pos, Block block) {
        if (!canUpdate(level, pos)) {
            return;
        }
        if (neighboursLoaded(level, pos)) {
            level.updateNeighborsAt(pos, block);
            return;
        }
        for (Direction direction : ORDER) {
            BlockPos neighbour = pos.relative(direction);
            if (level.isLoaded(neighbour)) {
                level.neighborChanged(neighbour, block, pos);
            }
        }
    }
}
