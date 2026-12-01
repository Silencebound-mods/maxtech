package dev.silencebound.maxtech.lib.multiblock;

import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.function.LongPredicate;

/**
 * A core and its state, the api's view of its multiblock. A dead view (its core broke, or its elected multiblock merged
 * into another) keeps its core, placed time and state and has no members. Server thread.
 */
final class CoreView<S> implements Multiblock<S> {
    private final MultiblockType<S> type;
    private final long placedAt;
    private final S state;
    long pos;
    Group<S> group;
    boolean formed;
    boolean dead;

    CoreView(MultiblockType<S> type, long pos, long placedAt, S state, Group<S> group) {
        this.type = type;
        this.pos = pos;
        this.placedAt = placedAt;
        this.state = state;
        this.group = group;
    }

    /** Whether this core was placed before {@code other} (then the lower position): the older one survives. */
    boolean olderThan(CoreView<S> other) {
        return placedAt != other.placedAt ? placedAt < other.placedAt : pos < other.pos;
    }

    @Override
    public MultiblockType<S> type() {
        return type;
    }

    @Override
    public long core() {
        return pos;
    }

    @Override
    public long placedAt() {
        return placedAt;
    }

    @Override
    public S state() {
        return state;
    }

    @Override
    public boolean formed() {
        return formed;
    }

    @Override
    public boolean conflict() {
        return !dead && type.coreMode() == CoreMode.DESIGNATED && group.cores.size() > 1;
    }

    @Override
    public LongCollection members() {
        return dead ? LongSets.emptySet() : group.activeView;
    }

    @Override
    public LongCollection darkMembers() {
        return dead ? LongSets.emptySet() : group.darkView;
    }

    @Override
    public int size() {
        return dead ? 0 : group.size();
    }

    @Override
    public int limit() {
        return group.limit;
    }

    @Override
    public boolean contains(long pos) {
        return !dead && group.contains(pos);
    }

    @Override
    public int count(LongPredicate test) {
        if (dead) {
            return 0;
        }
        int count = 0;
        for (LongIterator it = group.active.iterator(); it.hasNext();) {
            if (test.test(it.nextLong())) {
                count++;
            }
        }
        for (LongIterator it = group.dark.iterator(); it.hasNext();) {
            if (test.test(it.nextLong())) {
                count++;
            }
        }
        return count;
    }

    @Override
    public String toString() {
        return "Multiblock[" + type.id() + " core " + pos + ", " + size() + " members]";
    }
}
