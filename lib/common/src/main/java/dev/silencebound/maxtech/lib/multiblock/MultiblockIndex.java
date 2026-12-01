package dev.silencebound.maxtech.lib.multiblock;

import dev.silencebound.maxtech.lib.api.multiblock.ConflictRule;
import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.JoinRule;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongLists;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * One {@link MultiblockType}'s multiblocks in one level: position to multiblock for every known member, and the rules
 * that keep it right as blocks are placed and broken (design: the Lib multiblock helper, decisions of 2026-12-01).
 *
 * <ul>
 * <li>Place: next to no multiblock a new one (elected, or a designated core) or a part that belongs to none; next to
 * one the block joins it in O(1), dark when the multiblock is at its limit and outside it at the ceiling; next to
 * several they merge into the oldest (designated: their cores now conflict), moving the smaller member sets,
 * O(smaller), and relabelling none (a merged group forwards to the survivor). A loaded member next to the block that
 * belongs to no multiblock (over a ceiling before, or a part without a core) makes the survivor fill at once.</li>
 * <li>Break: the member leaves at once, a dark one lights in its place, and the group is dirty; {@link #refill} (the
 * caller's one coalesced tick at the returned core) fills again from the cores, O(limit x 6) reads. Members the fill no
 * longer reaches form new elected multiblocks ({@code split}); designated ones keep the cores they reach, and parts
 * without a core leave. A broken elected core hands its state to the first active member; a broken designated core
 * unforms.</li>
 * <li>Unloaded blocks are never read: a known member there stays, and the fill crosses it only to other known
 * members.</li>
 * </ul>
 *
 * Server thread. Hot calls ({@link #placed}, {@link #removed}, the fill) use no streams, lambdas or boxing.
 */
public final class MultiblockIndex<S> {
    private static final Direction[] SIDES = Direction.values();

    private final MultiblockType<S> type;
    private final MultiblockLogic<S> logic;
    private final MultiblockGrid grid;
    private final JoinRule join;
    private final boolean designated;
    private final Long2ObjectOpenHashMap<Group<S>> index = new Long2ObjectOpenHashMap<>();
    /** The groups next to a placed block; reused. */
    private final ReferenceArrayList<Group<S>> neighbours = new ReferenceArrayList<>(6);

    public MultiblockIndex(MultiblockType<S> type, MultiblockGrid grid) {
        this.type = type;
        this.logic = type.logic();
        this.grid = grid;
        this.join = type.joinRule();
        this.designated = type.coreMode() == CoreMode.DESIGNATED;
    }

    /** The multiblock the block at {@code pos} belongs to: its oldest core's view; empty when none. */
    public Optional<Multiblock<S>> multiblock(long pos) {
        return Optional.ofNullable(at(pos));
    }

    /** {@link #multiblock} without the {@code Optional}, for hot paths. */
    public @Nullable Multiblock<S> at(long pos) {
        Group<S> group = find(pos);
        return group == null ? null : group.primary();
    }

    /** The view of the core at {@code pos}; empty when no core of this index stands there. */
    public Optional<Multiblock<S>> core(long pos) {
        Group<S> group = find(pos);
        return group == null ? Optional.empty() : Optional.ofNullable(group.coreAt(pos));
    }

    /** Whether the group of the block at {@code pos} waits for a {@link #refill}. */
    public boolean dirty(long pos) {
        Group<S> group = find(pos);
        return group != null && group.dirty;
    }

    /** A block that the grid now reports at {@code pos} was placed at game time {@code now}. */
    public void placed(long pos, long now) {
        if (index.containsKey(pos) || !grid.isLoaded(pos)) {
            return;
        }
        MemberRole role = role(grid.role(pos));
        if (role == MemberRole.NONE) {
            return;
        }
        neighbours.clear();
        boolean orphanNext = false;
        for (Direction side : SIDES) {
            long next = BlockPos.offset(pos, side);
            if (!join.joins(pos, side, next) || !grid.isLoaded(next)) {
                continue;
            }
            MemberRole nextRole = role(grid.role(next));
            if (nextRole == MemberRole.NONE || (designated && role == MemberRole.CORE && nextRole == MemberRole.CORE)) {
                continue;
            }
            Group<S> group = find(next);
            if (group == null) {
                orphanNext = true;
            } else if (!neighbours.contains(group)) {
                neighbours.add(group);
            }
        }
        if (neighbours.isEmpty()) {
            if (designated && role != MemberRole.CORE) {
                // A part next to no core: no multiblock yet.
                return;
            }
            Group<S> group = newGroup(pos, now, type.newState());
            if (designated) {
                updateFormed(group);
            } else {
                group.primary().formed = true;
                logic.formed(group.primary());
            }
            if (orphanNext) {
                refill(group, now);
            }
            return;
        }
        Group<S> survivor = neighbours.get(0);
        for (int i = 1; i < neighbours.size(); i++) {
            if (neighbours.get(i).primary().olderThan(survivor.primary())) {
                survivor = neighbours.get(i);
            }
        }
        if (survivor.size() >= type.ceiling()) {
            // At the ceiling: the block stays outside every multiblock.
            return;
        }
        if (role == MemberRole.CORE && designated) {
            survivor.addCore(new CoreView<>(type, pos, now, type.newState(), survivor));
        }
        survivor.dark.add(pos);
        index.put(pos, survivor);
        LongArrayList orphaned = new LongArrayList();
        for (int i = 0; i < neighbours.size(); i++) {
            Group<S> other = neighbours.get(i);
            if (other != survivor) {
                absorb(survivor, other);
            }
        }
        rebalance(survivor, orphaned);
        // Events last: the logic sees the finished multiblock.
        for (int i = 0; i < neighbours.size(); i++) {
            Group<S> other = neighbours.get(i);
            if (other != survivor && !designated) {
                logic.merged(survivor.primary(), other.primary());
            }
        }
        LongList added = index.containsKey(pos) ? LongLists.singleton(pos) : LongLists.EMPTY_LIST;
        logic.changed(survivor.primary(), added, orphaned);
        if (designated) {
            updateFormed(survivor);
        }
        if (orphanNext) {
            refill(survivor, now);
        }
    }

    /**
     * The block at {@code pos} was broken. Returns the multiblock whose core should {@link #refill} on its next tick,
     * or null when nothing is left to fill.
     */
    public @Nullable Multiblock<S> removed(long pos) {
        Group<S> group = find(pos);
        if (group == null) {
            return null;
        }
        index.remove(pos);
        if (!group.active.remove(pos)) {
            group.dark.remove(pos);
        }
        CoreView<S> core = group.coreAt(pos);
        if (core == null) {
            rebalance(group, new LongArrayList());
            logic.changed(group.primary(), LongLists.EMPTY_LIST, LongLists.singleton(pos));
        } else if (!designated) {
            if (group.size() == 0) {
                core.dead = true;
                core.formed = false;
                logic.unformed(core);
                return null;
            }
            core.pos = group.active.isEmpty() ? group.dark.firstLong() : group.active.firstLong();
            rebalance(group, new LongArrayList());
            logic.coreMoved(core, pos);
            logic.changed(core, LongLists.EMPTY_LIST, LongLists.singleton(pos));
        } else {
            group.cores.remove(core);
            core.dead = true;
            if (core.formed) {
                core.formed = false;
                logic.unformed(core);
            }
            if (group.cores.isEmpty()) {
                // The parts reach no core any more.
                dissolve(group);
                return null;
            }
            rebalance(group, new LongArrayList());
            updateFormed(group);
        }
        group.dirty = true;
        return group.primary();
    }

    /** Fills the multiblock of the block at {@code pos} again from its cores, at game time {@code now}. */
    public void refill(long pos, long now) {
        Group<S> group = find(pos);
        if (group != null) {
            refill(group, now);
        }
    }

    /** The type's limit for the multiblock at {@code pos} may have changed (research, config): lights or darkens. */
    public void updateLimit(long pos) {
        Group<S> group = find(pos);
        if (group == null) {
            return;
        }
        int old = group.limit;
        group.limit = type.limit(group.primary());
        if (old == group.limit) {
            return;
        }
        LongArrayList orphaned = new LongArrayList();
        rebalance(group, orphaned);
        logic.limitChanged(group.primary(), old);
        if (!orphaned.isEmpty()) {
            logic.changed(group.primary(), LongLists.EMPTY_LIST, orphaned);
        }
    }

    private MemberRole role(MemberRole role) {
        return !designated && role == MemberRole.CORE ? MemberRole.MEMBER : role;
    }

    private @Nullable Group<S> find(long pos) {
        Group<S> group = index.get(pos);
        if (group == null) {
            return null;
        }
        Group<S> root = rootOf(group);
        for (Group<S> next = group.forward; next != null && next != root; next = group.forward) {
            group.forward = root;
            group = next;
        }
        return root;
    }

    private Group<S> newGroup(long core, long now, S state) {
        Group<S> group = new Group<>();
        group.addCore(new CoreView<>(type, core, now, state, group));
        group.active.add(core);
        index.put(core, group);
        group.limit = type.limit(group.primary());
        return group;
    }

    /** Moves {@code from}'s members and cores into {@code into}; O(smaller). The caller rebalances. */
    private void absorb(Group<S> into, Group<S> from) {
        if (from.size() > into.size()) {
            into.swapSets(from);
        }
        for (LongIterator it = from.active.iterator(); it.hasNext();) {
            into.active.add(it.nextLong());
        }
        for (LongIterator it = from.dark.iterator(); it.hasNext();) {
            into.dark.add(it.nextLong());
        }
        from.active.clear();
        from.dark.clear();
        from.forward = into;
        if (designated) {
            for (int i = 0; i < from.cores.size(); i++) {
                into.addCore(from.cores.get(i));
            }
            from.cores.clear();
            // An empty group answers its old primary for the merged event; designated groups fire none.
        } else {
            CoreView<S> absorbed = from.primary();
            absorbed.dead = true;
            absorbed.formed = false;
        }
        into.dirty |= from.dirty;
    }

    /**
     * Restores the order rules: cores first, at most the ceiling (the rest leave, into {@code orphaned}), the first
     * {@code limit} active and the rest dark.
     */
    private void rebalance(Group<S> group, LongArrayList orphaned) {
        int ceiling = type.ceiling();
        for (int i = group.cores.size() - 1; i >= 0; i--) {
            long core = group.cores.get(i).pos;
            group.dark.remove(core);
            group.active.addAndMoveToFirst(core);
        }
        while (group.size() > ceiling) {
            long out = group.dark.isEmpty() ? group.active.removeLastLong() : group.dark.removeLastLong();
            index.remove(out);
            orphaned.add(out);
        }
        while (group.active.size() > group.limit && group.active.size() > group.cores.size()) {
            group.dark.addAndMoveToFirst(group.active.removeLastLong());
        }
        while (group.active.size() < group.limit && !group.dark.isEmpty()) {
            group.active.add(group.dark.removeFirstLong());
        }
    }

    /** Designated: which cores work now; fires {@code formed} and {@code unformed} for those that changed. */
    private void updateFormed(Group<S> group) {
        int count = group.cores.size();
        boolean oldestWins = type.conflictRule() == ConflictRule.OLDEST_WINS;
        for (int i = 0; i < count; i++) {
            CoreView<S> core = group.cores.get(i);
            boolean works = count == 1 || (oldestWins && i == 0);
            if (works != core.formed) {
                core.formed = works;
                if (works) {
                    logic.formed(core);
                } else {
                    logic.unformed(core);
                }
            }
        }
    }

    private void dissolve(Group<S> group) {
        for (LongIterator it = group.active.iterator(); it.hasNext();) {
            index.remove(it.nextLong());
        }
        for (LongIterator it = group.dark.iterator(); it.hasNext();) {
            index.remove(it.nextLong());
        }
        group.active.clear();
        group.dark.clear();
        group.dirty = false;
    }

    /** One fill's findings: per component its members in fill order, and the other groups it touched. */
    private static final class Fill<S> {
        final Long2IntOpenHashMap component = new Long2IntOpenHashMap();
        final ObjectArrayList<LongArrayList> members = new ObjectArrayList<>();
        final LongArrayList skipped = new LongArrayList();
        final IntArrayList touchComponent = new IntArrayList();
        final ReferenceArrayList<Group<S>> touchGroup = new ReferenceArrayList<>();

        Fill() {
            component.defaultReturnValue(-1);
        }
    }

    private void refill(Group<S> group, long now) {
        group.dirty = false;
        int ceiling = type.ceiling();
        Fill<S> fill = new Fill<>();
        // Designated: one component per set of cores that reach each other; elected: the core's.
        for (int i = 0; i < group.cores.size(); i++) {
            long core = group.cores.get(i).pos;
            if (!fill.component.containsKey(core)) {
                fill(group, core, fill, ceiling);
            }
        }
        // Members over the ceiling leave rather than form multiblocks of their own.
        for (int i = 0; i < fill.skipped.size(); i++) {
            fill.component.putIfAbsent(fill.skipped.getLong(i), Integer.MAX_VALUE);
        }
        LongArrayList lost = new LongArrayList();
        LongArrayList removed = new LongArrayList();
        collectLost(group.active, fill, lost, removed);
        collectLost(group.dark, fill, lost, removed);
        if (!designated) {
            for (int i = 0; i < lost.size(); i++) {
                if (!fill.component.containsKey(lost.getLong(i))) {
                    fill(group, lost.getLong(i), fill, ceiling);
                }
            }
        }
        LongArrayList added = new LongArrayList();
        LongArrayList main = fill.members.get(0);
        for (int i = 0; i < main.size(); i++) {
            if (!group.contains(main.getLong(i))) {
                added.add(main.getLong(i));
            }
        }
        // Parts: designated components beyond the first take their cores along; elected lost groups get new states.
        ObjectArrayList<Group<S>> groups = new ObjectArrayList<>(fill.members.size());
        groups.add(group);
        ObjectArrayList<CoreView<S>> cores = new ObjectArrayList<>(group.cores);
        group.cores.clear();
        for (int c = 1; c < fill.members.size(); c++) {
            Group<S> part = new Group<>();
            if (!designated) {
                long first = fill.members.get(c).getLong(0);
                part.addCore(new CoreView<>(type, first, now, type.newState(), part));
                part.primary().formed = true;
            }
            groups.add(part);
        }
        if (!designated) {
            group.addCore(cores.get(0));
        } else {
            for (int i = 0; i < cores.size(); i++) {
                CoreView<S> core = cores.get(i);
                groups.get(fill.component.get(core.pos)).addCore(core);
            }
        }
        // Members that no component took leave.
        LongArrayList orphaned = new LongArrayList();
        for (int i = 0; i < lost.size(); i++) {
            int c = fill.component.get(lost.getLong(i));
            if (c < 0 || c >= fill.members.size()) {
                index.remove(lost.getLong(i));
                orphaned.add(lost.getLong(i));
            }
        }
        int oldLimit = group.limit;
        for (int c = 0; c < groups.size(); c++) {
            Group<S> target = groups.get(c);
            LongArrayList order = fill.members.get(c);
            target.limit = type.limit(target.primary());
            LongLinkedOpenHashSet active = new LongLinkedOpenHashSet();
            LongLinkedOpenHashSet dark = new LongLinkedOpenHashSet();
            for (int i = 0; i < order.size(); i++) {
                long pos = order.getLong(i);
                (i < target.limit ? active : dark).add(pos);
                index.put(pos, target);
            }
            target.setSets(active, dark);
            rebalance(target, orphaned);
        }
        if (group.limit != oldLimit) {
            logic.limitChanged(group.primary(), oldLimit);
        }
        if (!added.isEmpty() || !removed.isEmpty()) {
            logic.changed(group.primary(), added, removed);
        }
        if (groups.size() > 1) {
            List<Multiblock<S>> parts = new ObjectArrayList<>(groups.size() - 1);
            for (int c = 1; c < groups.size(); c++) {
                parts.add(groups.get(c).primary());
            }
            logic.split(group.primary(), parts);
        }
        if (designated) {
            for (int c = 0; c < groups.size(); c++) {
                updateFormed(groups.get(c));
            }
        }
        mergeTouching(fill, groups);
    }

    /** Adds to {@code lost} and {@code removed} the members of {@code set} outside the first component. */
    private static <S> void collectLost(LongLinkedOpenHashSet set, Fill<S> fill, LongArrayList lost,
            LongArrayList removed) {
        for (LongIterator it = set.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (fill.component.get(pos) != 0) {
                lost.add(pos);
                removed.add(pos);
            }
        }
    }

    /** Groups that a fill found touching another multiblock merge into the oldest (designated: conflict). */
    private void mergeTouching(Fill<S> fill, ObjectArrayList<Group<S>> groups) {
        for (int i = 0; i < fill.touchGroup.size(); i++) {
            Group<S> a = rootOf(groups.get(fill.touchComponent.getInt(i)));
            Group<S> b = rootOf(fill.touchGroup.get(i));
            if (a == b || a.cores.isEmpty() || b.cores.isEmpty()) {
                continue;
            }
            Group<S> survivor = b.primary().olderThan(a.primary()) ? b : a;
            Group<S> other = survivor == a ? b : a;
            absorb(survivor, other);
            LongArrayList orphaned = new LongArrayList();
            rebalance(survivor, orphaned);
            if (designated) {
                updateFormed(survivor);
            } else {
                logic.merged(survivor.primary(), other.primary());
            }
            if (!orphaned.isEmpty()) {
                logic.changed(survivor.primary(), LongLists.EMPTY_LIST, orphaned);
            }
        }
    }

    private static <S> Group<S> rootOf(Group<S> group) {
        Group<S> root = group;
        for (Group<S> next = group.forward; next != null; next = next.forward) {
            root = next;
        }
        return root;
    }

    /**
     * Breadth-first from {@code start} as a new component of {@code fill}: members of {@code group} and members of no
     * multiblock, joined by the join rule (designated cores never to cores), nearest first, up to {@code ceiling}.
     * Across an unloaded block only known members of {@code group} count.
     */
    private void fill(Group<S> group, long start, Fill<S> fill, int ceiling) {
        int component = fill.members.size();
        LongArrayList out = new LongArrayList();
        fill.members.add(out);
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        fill.component.put(start, component);
        out.add(start);
        queue.enqueue(start);
        while (!queue.isEmpty()) {
            long at = queue.dequeueLong();
            boolean atLoaded = grid.isLoaded(at);
            boolean atCore = designated && isCore(group, at, atLoaded);
            for (Direction side : SIDES) {
                long next = BlockPos.offset(at, side);
                if (fill.component.containsKey(next) || !join.joins(at, side, next)) {
                    continue;
                }
                Group<S> owner = find(next);
                MemberRole role;
                if (!atLoaded || !grid.isLoaded(next)) {
                    if (owner != group) {
                        continue;
                    }
                    role = designated && group.coreAt(next) != null ? MemberRole.CORE : MemberRole.MEMBER;
                } else {
                    role = role(grid.role(next));
                    if (role == MemberRole.NONE || (atCore && role == MemberRole.CORE)) {
                        continue;
                    }
                    if (owner != null && owner != group) {
                        fill.touchComponent.add(component);
                        fill.touchGroup.add(owner);
                        continue;
                    }
                    if (owner == null && role == MemberRole.CORE) {
                        // A designated core joins only when placed.
                        continue;
                    }
                }
                if (atCore && role == MemberRole.CORE) {
                    continue;
                }
                if (out.size() >= ceiling) {
                    if (owner == group) {
                        fill.skipped.add(next);
                    }
                    continue;
                }
                fill.component.put(next, component);
                out.add(next);
                queue.enqueue(next);
            }
        }
    }

    private boolean isCore(Group<S> group, long pos, boolean loaded) {
        return loaded ? grid.role(pos) == MemberRole.CORE : group.coreAt(pos) != null;
    }
}
