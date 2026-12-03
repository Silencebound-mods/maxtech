package dev.silencebound.maxtech.lib.logic;

import dev.silencebound.maxtech.lib.api.logic.LogicList;
import dev.silencebound.maxtech.lib.api.logic.NodeKey;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The list a list slot of a running rule holds ({@link PortType#LIST}), made once with room for
 * {@link LogicList#MAX_SIZE} entries and reused. A node writes it in place between {@link #begin} and {@link #end},
 * which says whether the contents changed, so writing the same list again marks nothing and nothing allocates. Server
 * thread only.
 */
public final class LiveList implements LogicList, LogicList.Writer {
    private final @Nullable NodeKey[] keys = new NodeKey[MAX_SIZE];
    private final long[] amounts = new long[MAX_SIZE];
    private int size;
    /** While writing: the size before {@link #begin}, the limit, and whether an entry differed. */
    private int before;
    private int limit = MAX_SIZE;
    private boolean differs;

    /** Starts writing afresh, taking at most {@code limit} entries (within 0 and {@link LogicList#MAX_SIZE}). */
    void begin(int limit) {
        before = size;
        size = 0;
        differs = false;
        this.limit = Math.clamp(limit, 0, MAX_SIZE);
    }

    /**
     * Starts writing afresh again within the same run; the result counts as changed, since the first writing already
     * overwrote what it would be compared with.
     */
    void restart(int limit) {
        size = 0;
        differs = true;
        this.limit = Math.clamp(limit, 0, MAX_SIZE);
    }

    /**
     * Drops the entries past {@code limit}: a list written before the server lowered its limit is read as the limit
     * allows, without waiting for its node to run again. Not a change of the list (its readers are running).
     */
    void trim(int limit) {
        int most = Math.clamp(limit, 0, MAX_SIZE);
        for (int i = most; i < size; i++) {
            keys[i] = null;
        }
        if (size > most) {
            size = most;
            before = most;
        }
    }

    /** Ends writing; whether the list differs from the one before {@link #begin}. */
    boolean end() {
        boolean changed = differs || size != before;
        // Entries are written from 0 up, so the stale ones past the end run until the first empty one.
        for (int i = size; i < MAX_SIZE && keys[i] != null; i++) {
            keys[i] = null;
        }
        before = size;
        return changed;
    }

    @Override
    public boolean add(NodeKey key, long amount) {
        if (size >= limit) {
            return false;
        }
        long kept = Math.clamp(amount, -SettingSpec.MAX_NUMBER, SettingSpec.MAX_NUMBER);
        if (size >= before || amounts[size] != kept || !Objects.equals(keys[size], key)) {
            differs = true;
        }
        keys[size] = key;
        amounts[size] = kept;
        size++;
        return true;
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public int capacity() {
        return limit;
    }

    @Override
    public NodeKey key(int index) {
        NodeKey key = index < size ? keys[index] : null;
        if (key == null) {
            throw new IndexOutOfBoundsException("Entry " + index + " of a list of " + size);
        }
        return key;
    }

    @Override
    public long amount(int index) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("Entry " + index + " of a list of " + size);
        }
        return amounts[index];
    }
}
