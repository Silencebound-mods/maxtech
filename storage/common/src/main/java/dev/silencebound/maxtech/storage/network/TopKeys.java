package dev.silencebound.maxtech.storage.network;

import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongMaps;
import java.util.function.IntPredicate;

/**
 * The keys with the largest totals, found in one pass over a totals map with a sorted buffer of the wanted size: a key
 * below the buffer's smallest is skipped with one comparison, so nothing is sorted and nothing allocated. Equal totals
 * are ordered by key id, so the result does not flicker as the map's iteration order changes. Pure, any thread.
 */
public final class TopKeys {
    private TopKeys() {
    }

    /**
     * Writes the keys of {@code totals} that {@code accept} lets through and have a total above 0 into {@code ids} and
     * {@code counts}, the largest total first, at most {@code ids.length} of them; returns how many.
     */
    public static int select(Int2LongMap totals, IntPredicate accept, int[] ids, long[] counts) {
        int wanted = Math.min(ids.length, counts.length);
        if (wanted == 0) {
            return 0;
        }
        int found = 0;
        var it = Int2LongMaps.fastIterator(totals);
        while (it.hasNext()) {
            Int2LongMap.Entry entry = it.next();
            long count = entry.getLongValue();
            int id = entry.getIntKey();
            if (count <= 0 || (found == wanted && !before(count, id, counts[wanted - 1], ids[wanted - 1]))
                    || !accept.test(id)) {
                continue;
            }
            int at = found < wanted ? found : wanted - 1;
            while (at > 0 && before(count, id, counts[at - 1], ids[at - 1])) {
                counts[at] = counts[at - 1];
                ids[at] = ids[at - 1];
                at--;
            }
            counts[at] = count;
            ids[at] = id;
            if (found < wanted) {
                found++;
            }
        }
        return found;
    }

    /** Whether (count, id) goes before (otherCount, otherId): larger total first, then lower id. */
    private static boolean before(long count, int id, long otherCount, int otherId) {
        return count > otherCount || (count == otherCount && id < otherId);
    }
}
