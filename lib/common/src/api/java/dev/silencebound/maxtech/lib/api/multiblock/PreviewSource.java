package dev.silencebound.maxtech.lib.api.multiblock;

import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;

/**
 * What the multiblock preview shows for one {@link MultiblockType}, registered with {@link MultiblockPreviews}: the
 * cells where the held block would go, whether one more helps, and the multiblock's {@link Need}s. Lib adds the members
 * and the conflict flag itself. {@link FreeFormPreview} is the source for free-form types. Called on the server thread
 * at most every {@link MultiblockPreviews#REQUEST_TICKS} ticks per player holding a member block, never otherwise.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface PreviewSource<S> {
    /**
     * Fills {@code out} for a player holding a block in state {@code held} near {@code multiblock}; {@code members} are
     * the members the preview shows (core first, at most {@link MultiblockPreviews#MAX_MEMBERS}).
     */
    void preview(ServerLevel level, Multiblock<S> multiblock, LongList members, BlockState held, Sink out);

    /** Receives a preview; valid only during {@link #preview}. */
    @ApiStatus.Experimental
    interface Sink {
        /**
         * Adds a cell where the held block would join, shown as a ghost cube; cells past
         * {@link MultiblockPreviews#MAX_GROWTH} are dropped.
         */
        void growth(long cell);

        /** Whether the preview holds {@link MultiblockPreviews#MAX_GROWTH} growth cells already. */
        boolean growthFull();

        /** Whether one more of the held block raises what the multiblock can do: green ghosts, else amber. */
        void helps(boolean helps);

        /** Adds a line; lines past {@link MultiblockPreviews#MAX_NEEDS} are dropped. */
        void need(Need need);
    }
}
