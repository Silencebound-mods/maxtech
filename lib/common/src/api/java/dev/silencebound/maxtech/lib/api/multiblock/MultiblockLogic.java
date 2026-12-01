package dev.silencebound.maxtech.lib.api.multiblock;

import it.unimi.dsi.fastutil.longs.LongList;
import java.util.List;
import org.jetbrains.annotations.ApiStatus;

/**
 * What a {@link MultiblockType} does when its multiblocks change. Every method runs on the server thread, while a block
 * is placed or broken or in a coalesced refill, never per tick; all default to doing nothing. Don't place or break
 * members from inside a call. The lists are Lib's and valid only during the call.
 */
@ApiStatus.Experimental
public interface MultiblockLogic<S> {
    /** {@code multiblock} works now: a new elected multiblock, or a designated core without (or out of) a conflict. */
    default void formed(Multiblock<S> multiblock) {
    }

    /** Members joined ({@code added}) or left ({@code removed}) {@code multiblock}; either list may be empty. */
    default void changed(Multiblock<S> multiblock, LongList added, LongList removed) {
    }

    /**
     * Two elected multiblocks touched: {@code absorbed} is gone and its members belong to {@code survivor}, the one
     * placed first. {@code absorbed} still answers its core, placed time and state, so the logic can move what the
     * state holds into the survivor's (and drop at the absorbed core what doesn't fit).
     */
    default void merged(Multiblock<S> survivor, Multiblock<S> absorbed) {
    }

    /**
     * Members of the elected {@code original} no longer reach its core: each group of them is a new multiblock in
     * {@code parts}, with a new state from the type and its first member as core.
     */
    default void split(Multiblock<S> original, List<Multiblock<S>> parts) {
    }

    /**
     * {@code multiblock} stopped working: its core broke (an elected one only when it was the last member) or a
     * designated core met a conflict.
     */
    default void unformed(Multiblock<S> multiblock) {
    }

    /**
     * The elected core broke and the member now at {@link Multiblock#core()} holds the state, which was at
     * {@code oldCore}.
     */
    default void coreMoved(Multiblock<S> multiblock, long oldCore) {
    }

    /**
     * The size limit changed from {@code oldLimit} to {@link Multiblock#limit()}; dark members were lit or darkened.
     */
    default void limitChanged(Multiblock<S> multiblock, int oldLimit) {
    }
}
