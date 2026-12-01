package dev.silencebound.maxtech.lib.multiblock;

import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongCollections;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.jspecify.annotations.Nullable;

/**
 * The blocks of one multiblock that join each other: active members in fill order and dark ones, and its cores (one
 * when elected; one or more when designated, the oldest first). A merged group forwards to the group that absorbed it,
 * so a merge relabels no positions. Server thread.
 */
final class Group<S> {
    LongLinkedOpenHashSet active = new LongLinkedOpenHashSet();
    LongLinkedOpenHashSet dark = new LongLinkedOpenHashSet();
    LongCollection activeView = LongCollections.unmodifiable(active);
    LongCollection darkView = LongCollections.unmodifiable(dark);
    final ObjectArrayList<CoreView<S>> cores = new ObjectArrayList<>(1);
    int limit;
    boolean dirty;
    @Nullable
    Group<S> forward;

    int size() {
        return active.size() + dark.size();
    }

    boolean contains(long pos) {
        return active.contains(pos) || dark.contains(pos);
    }

    CoreView<S> primary() {
        return cores.get(0);
    }

    @Nullable
    CoreView<S> coreAt(long pos) {
        for (int i = 0; i < cores.size(); i++) {
            if (cores.get(i).pos == pos) {
                return cores.get(i);
            }
        }
        return null;
    }

    /** Adds {@code core} keeping the cores oldest first. */
    void addCore(CoreView<S> core) {
        int at = cores.size();
        while (at > 0 && core.olderThan(cores.get(at - 1))) {
            at--;
        }
        cores.add(at, core);
        core.group = this;
    }

    void setSets(LongLinkedOpenHashSet active, LongLinkedOpenHashSet dark) {
        this.active = active;
        this.dark = dark;
        this.activeView = LongCollections.unmodifiable(active);
        this.darkView = LongCollections.unmodifiable(dark);
    }

    /** Swaps the member sets with {@code other}'s. */
    void swapSets(Group<S> other) {
        LongLinkedOpenHashSet a = active;
        LongLinkedOpenHashSet d = dark;
        setSets(other.active, other.dark);
        other.setSets(a, d);
    }
}
