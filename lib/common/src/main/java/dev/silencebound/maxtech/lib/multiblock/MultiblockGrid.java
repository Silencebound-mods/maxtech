package dev.silencebound.maxtech.lib.multiblock;

import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;

/**
 * The blocks a {@link MultiblockIndex} reads: a level through the type's member rule, or a fake in tests. Positions are
 * {@code BlockPos.asLong()} values. Server thread; both calls must be cheap and must never load a chunk.
 */
public interface MultiblockGrid {
    /** Whether the block at {@code pos} can be read. */
    boolean isLoaded(long pos);

    /** What the block at {@code pos} is to the type; asked only for loaded positions. */
    MemberRole role(long pos);
}
