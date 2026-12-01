package dev.silencebound.maxtech.lib.api.research;

import org.jetbrains.annotations.ApiStatus;

/**
 * Told about progress in one tree, added with {@link Research#addListener}. Waiting machines need no listener: they
 * sleep on {@link Waiters}, which research wakes itself.
 * <p>
 * Threading: called on the server thread, inside the call that made the change; must not block.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface ResearchListener {
    /** {@code team} completed {@code entry}, by any option, a skip token or a command. */
    void completed(ResearchState team, ResearchTree.Entry entry);

    /** {@code team} earned a skip token from points. Default: nothing. */
    default void tokenEarned(ResearchState team) {
    }
}
