package dev.silencebound.maxtech.lib.client.logic;

import dev.silencebound.maxtech.lib.api.client.gui.Motion;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

/**
 * The glide of nodes to their new places after an align or tidy: each moved node is drawn at its old place and eases to
 * the new one. The graph already holds the new places; this only remembers how far to draw back. Times are the caller's
 * clock, so the glide is checkable without a client. Client thread only.
 */
final class Glide {
    private final int duration;
    /** Per moved node, the offset from its new place to its old one. */
    private final Int2ObjectOpenHashMap<int[]> offsets = new Int2ObjectOpenHashMap<>();
    private long start;

    Glide(int durationMillis) {
        this.duration = durationMillis;
    }

    /**
     * Starts gliding the nodes of {@code before} (ids to old x, y) to where {@code now} holds them, at time
     * {@code time}. With {@code animated} false nothing glides: the nodes are simply at their new places.
     */
    void start(Int2ObjectMap<int[]> before, Int2ObjectMap<? extends LogicNode<?>> now, long time, boolean animated) {
        offsets.clear();
        if (!animated) {
            return;
        }
        for (Int2ObjectMap.Entry<int[]> entry : before.int2ObjectEntrySet()) {
            LogicNode<?> node = now.get(entry.getIntKey());
            if (node != null && (node.x() != entry.getValue()[0] || node.y() != entry.getValue()[1])) {
                offsets.put(node.id(), new int[]{entry.getValue()[0] - node.x(), entry.getValue()[1] - node.y()});
            }
        }
        start = time;
    }

    /** Where {@code node} is drawn at {@code time}: x. */
    int x(LogicNode<?> node, long time) {
        int[] offset = offsets.isEmpty() ? null : offsets.get(node.id());
        return offset == null ? node.x() : node.x() + remaining(offset[0], time);
    }

    /** Where {@code node} is drawn at {@code time}: y. */
    int y(LogicNode<?> node, long time) {
        int[] offset = offsets.isEmpty() ? null : offsets.get(node.id());
        return offset == null ? node.y() : node.y() + remaining(offset[1], time);
    }

    private int remaining(int from, long time) {
        float t = Motion.progress(time - start, duration);
        return Math.round(from * (1.0F - Motion.easeOut(t)));
    }

    /** Whether any node is still drawn away from its place. */
    boolean active() {
        return !offsets.isEmpty();
    }

    /** Drops a glide that has run out. */
    void finish(long time) {
        if (!offsets.isEmpty() && time - start > duration) {
            offsets.clear();
        }
    }
}
