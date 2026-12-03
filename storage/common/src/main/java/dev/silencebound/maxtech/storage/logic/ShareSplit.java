package dev.silencebound.maxtech.storage.logic;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * Shares an amount out over targets: evenly, or levelled by what each target already holds and how long one unit takes
 * there. Pure arithmetic on caller arrays that allocates nothing; machine pools ({@link Pools}) and the crafting
 * dispatcher both split this way. Any thread.
 */
public final class ShareSplit {
    private ShareSplit() {
    }

    /**
     * Splits {@code amount} evenly over the first {@code n} targets into {@code share}: each gets the same, and the odd
     * units go to the first ones. All zero when there are no targets or nothing to share.
     */
    public static void even(int amount, int n, int[] share) {
        Arrays.fill(share, 0, n, 0);
        if (n == 0 || amount <= 0) {
            return;
        }
        int base = amount / n;
        int extra = amount % n;
        for (int i = 0; i < n; i++) {
            share[i] = base + (i < extra ? 1 : 0);
        }
    }

    /**
     * Water-filling over the first {@code n} targets: finds the smallest finish time {@code T} at which the targets
     * together can take {@code amount}, each target i finishing its load plus its share by {@code T}
     * ({@code (load + share) * ticks <= T}), then hands out the shares; units left over by rounding go to the targets
     * that finish soonest with one more, earliest first. {@code ticks} null counts one tick per unit everywhere. All
     * zero when there are no targets or nothing to share.
     */
    public static void level(int amount, int n, int[] load, int @Nullable [] ticks, int[] share) {
        Arrays.fill(share, 0, n, 0);
        if (n == 0 || amount <= 0) {
            return;
        }
        long low = 0;
        long high = 0;
        for (int i = 0; i < n; i++) {
            high = Math.max(high, (load[i] + (long) amount) * tick(ticks, i));
        }
        while (low < high) {
            long mid = low + (high - low) / 2;
            if (capacity(mid, n, load, ticks) >= amount) {
                high = mid;
            } else {
                low = mid + 1;
            }
        }
        // Everything that finishes strictly before T, then the rest one at a time to whoever is done soonest.
        long given = 0;
        for (int i = 0; i < n; i++) {
            long fits = Math.max(0, (low - 1) / tick(ticks, i) - load[i]);
            share[i] = (int) Math.min(fits, amount - given);
            given += share[i];
        }
        while (given < amount) {
            int best = 0;
            long bestFinish = Long.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                long finish = (load[i] + share[i] + 1L) * tick(ticks, i);
                if (finish < bestFinish) {
                    bestFinish = finish;
                    best = i;
                }
            }
            share[best]++;
            given++;
        }
    }

    private static long capacity(long time, int n, int[] load, int @Nullable [] ticks) {
        long total = 0;
        for (int i = 0; i < n; i++) {
            total += Math.max(0, time / tick(ticks, i) - load[i]);
        }
        return total;
    }

    private static long tick(int @Nullable [] ticks, int i) {
        return ticks == null ? 1 : Math.max(1, ticks[i]);
    }
}
