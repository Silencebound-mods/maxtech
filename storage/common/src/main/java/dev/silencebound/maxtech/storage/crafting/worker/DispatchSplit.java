package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.storage.logic.ShareSplit;
import org.jspecify.annotations.Nullable;

/**
 * The share of a batch each target gets under a {@link DispatchStrategy}. Pure arithmetic on arrays, so it is unit
 * tested on its own; {@link WorkerDispatch} feeds it the workers' loads and durations. Targets are given in the order
 * round robin should serve them.
 */
public final class DispatchSplit {
    private DispatchSplit() {
    }

    /**
     * Splits {@code crafts} over {@code load.length} targets.
     *
     * @param load
     *            crafts each target has in flight, at least 0
     * @param ticksPerCraft
     *            estimated ticks one craft takes at each target, at least 1 (only {@link DispatchStrategy#FASTEST}
     *            reads it)
     * @return crafts per target, summing to {@code crafts}; all zero when there are no targets or no crafts
     */
    public static int[] split(DispatchStrategy strategy, int crafts, int[] load, int[] ticksPerCraft) {
        int[] share = new int[load.length];
        split(strategy, crafts, load.length, load, ticksPerCraft, share);
        return share;
    }

    /**
     * {@link #split(DispatchStrategy, int, int[], int[])} over the first {@code n} targets of the arrays, writing the
     * shares into {@code share} (at least {@code n} long) and allocating nothing. The arithmetic is
     * {@link ShareSplit}'s, which logic's machine pools (M7L2) use too. {@code ticksPerCraft} may be null unless the
     * strategy is {@link DispatchStrategy#FASTEST}.
     */
    public static void split(DispatchStrategy strategy, int crafts, int n, int[] load, int @Nullable [] ticksPerCraft,
            int[] share) {
        switch (strategy) {
            case ROUND_ROBIN -> ShareSplit.even(crafts, n, share);
            case LOWEST_LOAD -> ShareSplit.level(crafts, n, load, null, share);
            case FASTEST -> ShareSplit.level(crafts, n, load, ticksPerCraft, share);
        }
    }
}
