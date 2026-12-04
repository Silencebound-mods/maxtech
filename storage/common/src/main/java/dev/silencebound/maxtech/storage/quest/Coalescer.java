package dev.silencebound.maxtech.storage.quest;

import it.unimi.dsi.fastutil.objects.Object2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns a stream of change marks into at most one check per key every {@code interval} ticks: the first mark of a key
 * that has not been checked lately is due at once, a mark within the interval after its last check is due when the
 * interval is over, and further marks before then add nothing. Pure; one thread.
 *
 * @param <K>
 *            what is checked (a team and a resource); needs equals and hashCode
 */
final class Coalescer<K> {
    private final int interval;
    /** Pending keys and the game time each is due, in mark order. */
    private final Object2LongLinkedOpenHashMap<K> pending = new Object2LongLinkedOpenHashMap<>();
    /** When each key was last handed out by {@link #due}. */
    private final Object2LongOpenHashMap<K> lastRun = new Object2LongOpenHashMap<>();

    Coalescer(int interval) {
        this.interval = interval;
        lastRun.defaultReturnValue(Long.MIN_VALUE);
    }

    /** Marks {@code key} changed at {@code now}; returns whether it became pending (it was not before). */
    boolean mark(K key, long now) {
        if (pending.containsKey(key)) {
            return false;
        }
        long last = lastRun.getLong(key);
        long due = last == Long.MIN_VALUE ? now : Math.max(now, last + interval);
        pending.put(key, due);
        return true;
    }

    /** Takes every pending key due at {@code now} or earlier, in mark order, and records {@code now} as its check. */
    List<K> due(long now) {
        List<K> out = new ArrayList<>();
        ObjectIterator<Object2LongMap.Entry<K>> it = pending.object2LongEntrySet().fastIterator();
        while (it.hasNext()) {
            Object2LongMap.Entry<K> entry = it.next();
            if (entry.getLongValue() <= now) {
                out.add(entry.getKey());
                lastRun.put(entry.getKey(), now);
                it.remove();
            }
        }
        // Keys not marked for a whole interval would answer "due at once" anyway; forget them so the map stays small.
        lastRun.object2LongEntrySet().removeIf(entry -> entry.getLongValue() + interval <= now);
        return out;
    }

    /** The earliest due time of a pending key, or -1 when none is pending. */
    long nextDue() {
        long next = -1;
        for (Object2LongMap.Entry<K> entry : pending.object2LongEntrySet()) {
            if (next < 0 || entry.getLongValue() < next) {
                next = entry.getLongValue();
            }
        }
        return next;
    }

    /** Forgets everything (a new server). */
    void clear() {
        pending.clear();
        lastRun.clear();
    }
}
