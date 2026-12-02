package dev.silencebound.maxtech.storage.crafting.cpu;

import dev.silencebound.maxtech.lib.api.multiblock.ConnectedFaces;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which faces of a crafting CPU block touch a block of the same formed cluster (B09 item 28): the six {@code down} to
 * {@code east} block state properties Lib writes for {@link CpuCluster#TYPE}'s connected textures
 * ({@link MultiblockConnections}). Pure; any thread.
 */
public final class CpuConnections {
    private CpuConnections() {
    }

    /** The bit of {@code side} in a connection mask. */
    public static int bit(Direction side) {
        return ConnectedFaces.connection(side);
    }

    /** The connection mask of a CPU block's state, by {@link #bit}; 0 for any other block. */
    public static int mask(BlockState state) {
        return MultiblockConnections.mask(state);
    }
}
