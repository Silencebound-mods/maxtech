package dev.silencebound.maxtech.storage.display.top;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.WeakHashMap;
import org.jspecify.annotations.Nullable;

/**
 * The items a network stores most of, for the screens that list them. One pass over the network's totals that keeps a
 * sorted buffer of {@link TopItems#MAX} keys ({@link NetworkState#topItems}), no sort, and a result shared by all the
 * screens of a network: the pass runs at most every {@link #REFRESH_TICKS} ticks and only when the contents changed
 * since the last one, so a quiet network costs nothing and a busy one costs one pass per interval whatever the number
 * of screens. Nothing runs unless a screen that someone sees asks. Held weakly per network, so a merge or split starts
 * again. Server thread only.
 */
public final class TopStored {
    /** Ticks between two passes over the totals (two seconds). */
    public static final int REFRESH_TICKS = 40;

    private static final WeakHashMap<NetworkState, TopStored> ALL = new WeakHashMap<>();

    private final int[] ids = new int[TopItems.MAX];
    private final long[] counts = new long[TopItems.MAX];
    private final @Nullable ItemKey[] keys = new ItemKey[TopItems.MAX];
    private int size;
    private long generation = Long.MIN_VALUE;
    private long scanned = Long.MIN_VALUE;
    private int passes;

    private TopStored() {
    }

    /** The top of {@code network}'s items, made when first asked for. */
    public static TopStored of(NetworkState network) {
        return ALL.computeIfAbsent(network, n -> new TopStored());
    }

    /**
     * Brings the list up to date at {@code now} (a pass when {@link #REFRESH_TICKS} passed and the contents changed)
     * and returns how many items it holds.
     */
    public int read(NetworkState network, long now) {
        long current = network.contents().generation();
        if (current != generation && (scanned == Long.MIN_VALUE || now - scanned >= REFRESH_TICKS || now < scanned)) {
            generation = current;
            scanned = now;
            passes++;
            size = network.topItems(ids, counts);
            for (int i = 0; i < size; i++) {
                StoredKey<?> key = network.storedKey(ids[i]);
                keys[i] = key != null && key.key() instanceof ItemKey item ? item : null;
            }
        }
        return size;
    }

    /** The item at {@code index} of the last read; null when its key was released since. */
    public @Nullable ItemKey key(int index) {
        return keys[index];
    }

    public long count(int index) {
        return counts[index];
    }

    /** Passes over the totals so far; tests and the perf test read it. */
    public int passes() {
        return passes;
    }
}
