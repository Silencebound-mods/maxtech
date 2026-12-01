package dev.silencebound.maxtech.lib.api.research;

import org.jetbrains.annotations.ApiStatus;

/**
 * An option that completes by itself once a team counter reaches a target, such as Storage's tasks. The mod counts with
 * {@link Research#count}; options naming the same {@link #counter} share one saved number. Implementations are
 * immutable records; the methods run on the server thread and must not block.
 */
@ApiStatus.Experimental
public interface CounterOption extends ResearchOption {
    /**
     * The name of the counter this option reads, saved with every team, so it must stay stable across releases (for
     * example {@code store_items/tag/c:ingots}).
     */
    String counter();

    /** The number the counter must reach, at least 1, with the tree's current {@code scale} applied (1 at standard). */
    long target(double scale);

    /**
     * Whether the counter keeps the highest value counted instead of adding them up (a level reached, not an amount).
     * The first option of the tree that names a counter decides this for it.
     */
    default boolean highest() {
        return false;
    }

    /**
     * Whether this option can be met in the running game; an option that names content the pack lacks answers false and
     * never completes its entry. Default true.
     */
    default boolean offered() {
        return true;
    }
}
