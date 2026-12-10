package dev.silencebound.maxtech.farms.stall;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/**
 * Which stalls of a row a client draws a live animal in (FM6 item 3b): at most {@code cap} per row, the nearest to the
 * camera. A frame's renderers do not know each other, so each row remembers the distance of its {@code cap}th nearest
 * stall of the last frame and admits the stalls up to it; the nearest set changes with a one frame lag when the camera
 * moves, and ties may admit a stall more. Allocates only when a row is first seen or its cap changes. Client render
 * thread only.
 */
public final class StallCrowd {
    /** Rows kept before the map is cleared (rows that left the view are never removed one by one). */
    private static final int MAX_ROWS = 512;

    private final Long2ObjectOpenHashMap<Row> rows = new Long2ObjectOpenHashMap<>();

    private static final class Row {
        long frame = Long.MIN_VALUE;
        int seen;
        double threshold = Double.POSITIVE_INFINITY;
        double[] nearest = new double[0];
    }

    /**
     * The key of the row a stall at ({@code x}, {@code y}, {@code z}) belongs to when its open side faces
     * {@code facing} (0 to 3): the stalls of a row stand side by side with one facing, on one line, on one layer.
     */
    public static long rowKey(int x, int y, int z, int facing) {
        int line = facing % 2 == 0 ? z : x;
        return ((long) line & 0x3FFFFFFL) << 28 | ((long) y & 0xFFFFL) << 4 | facing;
    }

    /**
     * Whether the stall of {@code row} at squared distance {@code distanceSq} from the camera draws its animal in frame
     * {@code frame}, with at most {@code cap} (at least 1) animals per row.
     */
    public boolean admit(long row, double distanceSq, int cap, long frame) {
        Row r = rows.get(row);
        if (r == null) {
            if (rows.size() >= MAX_ROWS) {
                rows.clear();
            }
            r = new Row();
            rows.put(row, r);
        }
        if (r.frame != frame) {
            if (frame - r.frame > 1 || r.nearest.length != cap) {
                r.threshold = Double.POSITIVE_INFINITY;
            } else {
                r.threshold = r.seen >= cap ? r.nearest[cap - 1] : Double.POSITIVE_INFINITY;
            }
            r.seen = 0;
            r.frame = frame;
            if (r.nearest.length != cap) {
                r.nearest = new double[cap];
            }
        }
        // Insert into the sorted list of this frame's cap nearest.
        int kept = Math.min(r.seen, cap);
        if (kept < cap || distanceSq < r.nearest[cap - 1]) {
            int at = Math.min(kept, cap - 1);
            while (at > 0 && r.nearest[at - 1] > distanceSq) {
                r.nearest[at] = r.nearest[at - 1];
                at--;
            }
            r.nearest[at] = distanceSq;
        }
        r.seen++;
        return distanceSq <= r.threshold;
    }
}
