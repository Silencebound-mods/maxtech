package dev.silencebound.maxtech.lib.api.research;

import org.jetbrains.annotations.ApiStatus;

/**
 * One way to complete a {@link ResearchEntry}; an entry lists several in {@code any_of} and any one completes it. In
 * JSON an option is an object whose {@code type} names its {@link ResearchOptionType}: {@code points} is built in
 * ({@link PointsOption}), the others are the types the tree registers ({@link TreeSpec.Builder#option}). Options that
 * count towards a number implement {@link CounterOption}; the rest are player actions the mod completes with
 * {@link Research#complete}. Implementations are immutable records (compared with {@code equals}); any thread.
 */
@ApiStatus.Experimental
public interface ResearchOption {
    /** The type this option is written as; its {@link ResearchOptionType#name} goes into {@code type}. */
    ResearchOptionType<?> type();

    /**
     * Whether this option can be met in the running game; an option that names content the pack lacks (an unknown item,
     * an unregistered puzzle) answers false, is shown as not offered and never completes its entry. Server thread.
     * Default true.
     */
    default boolean offered() {
        return true;
    }
}
