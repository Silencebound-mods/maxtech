package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/**
 * The value of a list wire ({@link LogicPortType#LIST}): up to {@link #MAX_SIZE} entries in order, each a
 * {@link NodeKey} with an amount. A host may allow fewer ({@link NodeContext#listLimit()}). The engine keeps one list
 * per wire and reuses it, so a view is valid only during the node's run that got it; read it there and keep nothing.
 * Server thread only; reading allocates nothing.
 */
@ApiStatus.Experimental
public interface LogicList {
    /** Most entries a list holds, whatever the host allows. */
    int MAX_SIZE = 64;

    /** How many entries the list holds, 0 to {@link #MAX_SIZE}. */
    int size();

    /** The key of entry {@code index}; throws {@link IndexOutOfBoundsException} outside 0 to {@code size() - 1}. */
    NodeKey key(int index);

    /** The amount of entry {@code index}; throws {@link IndexOutOfBoundsException} outside 0 to {@code size() - 1}. */
    long amount(int index);

    /**
     * Fills a list output while a node runs ({@link NodeContext#writeList}). It starts empty; the entries added during
     * the run are the output's new value, and the nodes it feeds run when that differs from before. Valid only during
     * the run that got it. Server thread only; adding allocates nothing.
     */
    @ApiStatus.Experimental
    interface Writer {
        /**
         * Adds an entry at the end; the amount is kept within {@link LogicSetting#MAX_NUMBER}. False, adding nothing,
         * once the list holds {@link #capacity()} entries.
         */
        boolean add(NodeKey key, long amount);

        /** How many entries were added so far. */
        int size();

        /** Most entries this list takes: the host's limit, at most {@link LogicList#MAX_SIZE}. */
        int capacity();
    }
}
