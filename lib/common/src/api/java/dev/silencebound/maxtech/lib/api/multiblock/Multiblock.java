package dev.silencebound.maxtech.lib.api.multiblock;

import it.unimi.dsi.fastutil.longs.LongCollection;
import java.util.function.LongPredicate;
import org.jetbrains.annotations.ApiStatus;

/**
 * One multiblock as its core sees it: the core's position and state, the members and whether it works. Positions are
 * {@code BlockPos.asLong()} values. A live view owned by Lib: read it on the server thread, don't keep the collections
 * past the current call, and never change them. In a {@link CoreMode#DESIGNATED} conflict every core has a view of its
 * own; they share the members.
 */
@ApiStatus.Experimental
public interface Multiblock<S> {
    /** The type this multiblock belongs to. */
    MultiblockType<S> type();

    /**
     * The core's position; in {@link CoreMode#ELECTED} mode it changes when the core breaks and a member takes over.
     */
    long core();

    /** When the core was placed (game time); the oldest multiblock survives a merge. */
    long placedAt();

    /** The state the core holds; never null. */
    S state();

    /**
     * Whether the multiblock works: true for an elected multiblock, and for a designated core without a conflict (or
     * the oldest core under {@link ConflictRule#OLDEST_WINS}).
     */
    boolean formed();

    /** Whether another designated core reaches the same parts; always false in {@link CoreMode#ELECTED} mode. */
    boolean conflict();

    /**
     * The active members in fill order, the core first; in a designated conflict every core is listed. Never empty
     * while the multiblock exists.
     */
    LongCollection members();

    /** Members over the size limit: they belong to the multiblock but add nothing. Empty when none. */
    LongCollection darkMembers();

    /** Every member, active and dark. */
    int size();

    /** How many members may be active: the type's limit for this core, at most the type's ceiling. */
    int limit();

    /** Whether the block at {@code pos} is a member, active or dark. */
    boolean contains(long pos);

    /** How many members, active and dark, {@code test} accepts. */
    int count(LongPredicate test);
}
