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
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongLists;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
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
 * without a core leave. A broken elected core hands its state to the first loaded member (none loaded: the multiblock
 * unforms and leaves the index, and reforms as a member's chunk loads); a broken designated core unforms.</li>
 * <li>Unloaded blocks are never read: a known member there stays, and the fill crosses it only to other known
 * members.</li>
 * <li>Load and unload: {@link #restore} puts a loaded core's saved multiblock back (O(members) inserts and one block
 * read per loaded member, to drop members broken while the core was away); {@link #unload} takes it out again without
 * events.</li>
 * </ul>
 *
 * Groups that wait for a refill are listed in {@link #refillCount()}/{@link #refillAt} for the caller to schedule.
 * Server thread. Hot calls ({@link #placed}, {@link #removed}, the fill) use no streams, lambdas or boxing and reuse
 * their lists; the lists handed to the logic are valid only during its call.
 */
public final class MultiblockIndex<S> {
    private static final Direction[] SIDES = Direction.values();
    private static final LongList NONE = LongLists.EMPTY_LIST;

    private final MultiblockType<S> type;
    private final MultiblockLogic<S> logic;
    private final MultiblockGrid grid;
    private final JoinRule join;
    private final boolean designated;
    private final Long2ObjectOpenHashMap<Group<S>> index = new Long2ObjectOpenHashMap<>();
    /** Cores whose groups wait for a refill since the caller last cleared the list. */
    private final LongArrayList refills = new LongArrayList();

    // Reused lists; each belongs to one step, so a step that calls another never shares one.
    private final ReferenceArrayList<Group<S>> neighbours = new ReferenceArrayList<>(6);
    private final LongArrayList one = new LongArrayList(1);
    private final LongArrayList orphaned = new LongArrayList();
    private final LongArrayList mergeOrphaned = new LongArrayList();
    private final LongArrayList lost = new LongArrayList();
    private final LongArrayList removedScratch = new LongArrayList();
    private final LongArrayList addedScratch = new LongArrayList();
    private final ObjectArrayList<Group<S>> groups = new ObjectArrayList<>();
    private final ObjectArrayList<CoreView<S>> coresScratch = new ObjectArrayList<>();
    private final ReferenceArrayList<Group<S>> touched = new ReferenceArrayList<>();
    private final Fill<S> fill = new Fill<>();

    public MultiblockIndex(MultiblockType<S> type, MultiblockGrid grid) {
        this(type, grid, type.logic());
    }

    /** An index whose events go to {@code logic} rather than the type's (Lib wraps it to mark cores for saving). */
    public MultiblockIndex(MultiblockType<S> type, MultiblockGrid grid, MultiblockLogic<S> logic) {
        this.type = type;
        this.logic = logic;
        this.grid = grid;
        this.join = type.joinRule();
        this.designated = type.coreMode() == CoreMode.DESIGNATED;
    }

    /** The type this index keeps. */
    public MultiblockType<S> type() {
        return type;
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
        return Optional.ofNullable(coreAt(pos));
    }

    /** {@link #core} without the {@code Optional}. */
    public @Nullable Multiblock<S> coreAt(long pos) {
        Group<S> group = find(pos);
        return group == null ? null : group.coreAt(pos);
    }

    /** Whether a core of this index stands at {@code pos}. */
    public boolean isCore(long pos) {
        return coreAt(pos) != null;
    }

    /** Whether the group of the block at {@code pos} waits for a {@link #refill}. */
    public boolean dirty(long pos) {
        Group<S> group = find(pos);
        return group != null && group.dirty;
    }

    /** How many positions the index knows, over all its multiblocks; for tests. */
    public int indexed() {
        return index.size();
    }

    /** How many refills were asked for since {@link #clearRefills}; the caller schedules one at each core. */
    public int refillCount() {
        return refills.size();
    }

    /** The core of the {@code i}th refill asked for. */
    public long refillAt(int i) {
        return refills.getLong(i);
    }

    /** Forgets the refills asked for, once the caller scheduled them. */
    public void clearRefills() {
        refills.clear();
    }

    /** A block that the grid now reports at {@code pos} was placed at game time {@code now}. */
    public void placed(long pos, long now) {
        if (!grid.isLoaded(pos)) {
            return;
        }
        MemberRole role = role(grid.role(pos));
        if (role == MemberRole.NONE || (index.containsKey(pos) && !takeCoreBack(pos, role))) {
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
        orphaned.clear();
        for (int i = 0; i < neighbours.size(); i++) {
            Group<S> other = neighbours.get(i);
            if (other != survivor) {
                absorb(survivor, other);
            }
        }
        rebalance(survivor, orphaned);
        // Events last: the logic sees the finished multiblock.
        if (neighbours.size() > 1) {
            if (!designated) {
                for (int i = 0; i < neighbours.size(); i++) {
                    Group<S> other = neighbours.get(i);
                    if (other != survivor) {
                        logic.merged(survivor.primary(), other.primary());
                    }
                }
            }
            // What the merge moved into the state may allow another limit.
            recomputeLimit(survivor, orphaned);
        }
        one.clear();
        if (index.get(pos) == survivor) {
            one.add(pos);
        }
        logic.changed(survivor.primary(), one, orphaned);
        if (designated) {
            updateFormed(survivor);
        }
        if (survivor.dirty) {
            refills.add(survivor.primary().pos);
        }
        if (orphanNext) {
            refill(survivor, now);
        }
    }

    /**
     * Whether the indexed {@code pos} is a designated core that another core's group holds as a part (it unloaded from
     * a conflict, see {@link #unload}) and was taken out of that group, so it can be placed again as a core; types that
     * save nothing take their cores back this way, the others in {@link #restore}.
     */
    private boolean takeCoreBack(long pos, MemberRole role) {
        if (!designated || role != MemberRole.CORE) {
            return false;
        }
        Group<S> group = find(pos);
        if (group == null || group.coreAt(pos) != null) {
            return false;
        }
        index.remove(pos);
        if (!group.active.remove(pos)) {
            group.dark.remove(pos);
        }
        return true;
    }

    /**
     * The block at {@code pos} was broken. Returns the multiblock whose core should {@link #refill} on its next tick
     * (also listed in {@link #refillAt}), or null when nothing is left to fill.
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
        one.clear();
        one.add(pos);
        orphaned.clear();
        CoreView<S> core = group.coreAt(pos);
        if (core == null) {
            rebalance(group, orphaned);
            logic.changed(group.primary(), NONE, one);
        } else if (!designated) {
            if (group.size() == 0) {
                core.dead = true;
                core.formed = false;
                logic.unformed(core);
                return null;
            }
            if (!handCoreOver(group, core)) {
                // No member is loaded to save the multiblock: it leaves the index and reforms as chunks load.
                for (LongIterator it = group.active.iterator(); it.hasNext();) {
                    index.remove(it.nextLong());
                }
                for (LongIterator it = group.dark.iterator(); it.hasNext();) {
                    index.remove(it.nextLong());
                }
                core.dead = true;
                core.formed = false;
                logic.unformed(core);
                return null;
            }
            rebalance(group, orphaned);
            logic.coreMoved(core, pos);
            logic.changed(core, NONE, one);
        } else {
            group.cores.remove(core);
            core.dead = true;
            if (core.formed) {
                core.formed = false;
                logic.unformed(core);
            }
            if (group.cores.isEmpty()) {
                // The parts reach no core any more: they leave with it.
                copyMembers(group, one);
                dissolve(group);
                logic.changed(core, NONE, one);
                return null;
            }
            rebalance(group, orphaned);
            logic.changed(group.primary(), NONE, one);
            updateFormed(group);
        }
        group.dirty = true;
        refills.add(group.primary().pos);
        return group.primary();
    }

    /** Gives {@code core} to the first loaded member, active before dark; false when none is loaded. */
    private boolean handCoreOver(Group<S> group, CoreView<S> core) {
        for (LongIterator it = group.active.iterator(); it.hasNext();) {
            long member = it.nextLong();
            if (grid.isLoaded(member)) {
                core.pos = member;
                return true;
            }
        }
        for (LongIterator it = group.dark.iterator(); it.hasNext();) {
            long member = it.nextLong();
            if (grid.isLoaded(member)) {
                core.pos = member;
                return true;
            }
        }
        return false;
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
        orphaned.clear();
        recomputeLimit(group, orphaned);
        if (!orphaned.isEmpty()) {
            logic.changed(group.primary(), NONE, orphaned);
        }
    }

    /**
     * The core at {@code core} loaded with what it saved: its placed time, state, active and dark members in order and
     * the limit at its last fill. Members already in another multiblock (taken while this core was unloaded) make the
     * two merge; loaded members that are no members any more, and a multiblock that saved no members ({@code complete}
     * false), ask for a refill. A limit other than the saved one tells the logic. Members in still-unloaded chunks are
     * taken on trust (blocks are never read there): one broken while away stays a ghost member until the next change at
     * or around it. Returns the core's view; a core the index already knows keeps its multiblock and ignores the saved
     * one.
     */
    public Multiblock<S> restore(long core, long placedAt, S state, LongList active, LongList dark, int savedLimit,
            boolean complete) {
        touched.clear();
        Group<S> existing = find(core);
        if (existing != null) {
            CoreView<S> known = existing.coreAt(core);
            if (known != null) {
                return known;
            }
            // Another multiblock's fill took this block as a member before it loaded: take it back, then merge.
            index.remove(core);
            if (!existing.active.remove(core)) {
                existing.dark.remove(core);
            }
            touched.add(existing);
        }
        Group<S> group = new Group<>();
        CoreView<S> view = new CoreView<>(type, core, placedAt, state, group);
        group.addCore(view);
        group.active.add(core);
        index.put(core, group);
        boolean dirty = !complete;
        dirty |= restoreInto(group, active, group.active);
        dirty |= restoreInto(group, dark, group.dark);
        view.formed = true;
        group.limit = type.limit(view);
        orphaned.clear();
        rebalance(group, orphaned);
        if (group.limit != savedLimit) {
            logic.limitChanged(view, savedLimit);
        }
        for (int i = 0; i < touched.size(); i++) {
            mergePair(rootOf(group), rootOf(touched.get(i)));
        }
        Group<S> root = rootOf(group);
        if (dirty || root.dirty) {
            root.dirty = true;
            refills.add(root.primary().pos);
        }
        return view;
    }

    /** Adds the saved {@code members} to {@code group}; returns whether any had to be left out. */
    private boolean restoreInto(Group<S> group, LongList members, LongLinkedOpenHashSet into) {
        int ceiling = type.ceiling();
        boolean dirty = false;
        for (int i = 0; i < members.size(); i++) {
            long pos = members.getLong(i);
            if (group.contains(pos)) {
                continue;
            }
            Group<S> owner = find(pos);
            if (owner != null) {
                if (!touched.contains(owner)) {
                    touched.add(owner);
                }
                continue;
            }
            if (group.size() >= ceiling || (grid.isLoaded(pos) && role(grid.role(pos)) == MemberRole.NONE)) {
                // Broken while the core was unloaded, or over a lowered ceiling.
                dirty = true;
                continue;
            }
            into.add(pos);
            index.put(pos, group);
        }
        return dirty;
    }

    /**
     * The core at {@code core} unloads: its multiblock leaves the index without events and is inactive until the core
     * loads again. A designated core in a conflict leaves alone; its position stays a part of the others until it loads
     * again and takes itself back ({@link #restore}, or {@link #placed} for a type that saves nothing).
     */
    public void unload(long core) {
        Group<S> group = find(core);
        if (group == null) {
            return;
        }
        CoreView<S> view = group.coreAt(core);
        if (view == null) {
            return;
        }
        if (group.cores.size() > 1) {
            group.cores.remove(view);
            updateFormed(group);
            return;
        }
        for (LongIterator it = group.active.iterator(); it.hasNext();) {
            index.remove(it.nextLong());
        }
        for (LongIterator it = group.dark.iterator(); it.hasNext();) {
            index.remove(it.nextLong());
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
        } else {
            // The absorbed view keeps its core, placed time and state for the merged event.
            CoreView<S> absorbed = from.primary();
            absorbed.dead = true;
            absorbed.formed = false;
        }
        into.dirty |= from.dirty;
    }

    /** Asks the type for the group's limit again; on a change rebalances and tells the logic. */
    private void recomputeLimit(Group<S> group, LongArrayList orphaned) {
        int old = group.limit;
        group.limit = type.limit(group.primary());
        if (old != group.limit) {
            rebalance(group, orphaned);
            logic.limitChanged(group.primary(), old);
        }
    }

    /**
     * Restores the order rules: cores first, at most the ceiling (the rest leave, into {@code orphaned}; cores never),
     * the first {@code limit} active and the rest dark.
     */
    private void rebalance(Group<S> group, LongArrayList orphaned) {
        int ceiling = type.ceiling();
        for (int i = group.cores.size() - 1; i >= 0; i--) {
            long core = group.cores.get(i).pos;
            group.dark.remove(core);
            group.active.addAndMoveToFirst(core);
        }
        while (group.size() > ceiling && (!group.dark.isEmpty() || group.active.size() > group.cores.size())) {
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

    private static <S> void copyMembers(Group<S> group, LongArrayList into) {
        for (LongIterator it = group.active.iterator(); it.hasNext();) {
            into.add(it.nextLong());
        }
        for (LongIterator it = group.dark.iterator(); it.hasNext();) {
            into.add(it.nextLong());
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

    /**
     * One fill's findings: per component its members in fill order, and the other groups it touched. Reused: the member
     * lists stay in {@code pool} between fills.
     */
    private static final class Fill<S> {
        final Long2IntOpenHashMap component = new Long2IntOpenHashMap();
        final ObjectArrayList<LongArrayList> members = new ObjectArrayList<>();
        final ObjectArrayList<LongArrayList> pool = new ObjectArrayList<>();
        final LongArrayList skipped = new LongArrayList();
        final IntArrayList touchComponent = new IntArrayList();
        final ReferenceArrayList<Group<S>> touchGroup = new ReferenceArrayList<>();

        Fill() {
            component.defaultReturnValue(-1);
        }

        void clear() {
            component.clear();
            members.clear();
            skipped.clear();
            touchComponent.clear();
            touchGroup.clear();
        }

        LongArrayList next() {
            int at = members.size();
            if (at == pool.size()) {
                pool.add(new LongArrayList());
            }
            LongArrayList list = pool.get(at);
            list.clear();
            members.add(list);
            return list;
        }
    }

    private void refill(Group<S> group, long now) {
        group.dirty = false;
        int ceiling = type.ceiling();
        Fill<S> fill = this.fill;
        fill.clear();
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
        LongArrayList lost = this.lost;
        LongArrayList removed = removedScratch;
        lost.clear();
        removed.clear();
        collectLost(group.active, fill, lost, removed);
        collectLost(group.dark, fill, lost, removed);
        if (!designated) {
            for (int i = 0; i < lost.size(); i++) {
                if (!fill.component.containsKey(lost.getLong(i))) {
                    fill(group, lost.getLong(i), fill, ceiling);
                }
            }
        }
        LongArrayList added = addedScratch;
        added.clear();
        LongArrayList main = fill.members.get(0);
        for (int i = 0; i < main.size(); i++) {
            if (!group.contains(main.getLong(i))) {
                added.add(main.getLong(i));
            }
        }
        // Designated parts compare their members with the shared ones before (a rare path, so it may allocate).
        @Nullable
        LongOpenHashSet before = null;
        if (designated && fill.members.size() > 1) {
            before = new LongOpenHashSet(group.size());
            before.addAll(group.active);
            before.addAll(group.dark);
        }
        // Parts: designated components beyond the first take their cores along; elected lost groups get new states.
        ObjectArrayList<Group<S>> groups = this.groups;
        groups.clear();
        groups.add(group);
        ObjectArrayList<CoreView<S>> cores = coresScratch;
        cores.clear();
        cores.addAll(group.cores);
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
        cores.clear();
        // Members that no component took leave.
        orphaned.clear();
        for (int i = 0; i < lost.size(); i++) {
            int c = fill.component.get(lost.getLong(i));
            if (c < 0 || c >= fill.members.size()) {
                index.remove(lost.getLong(i));
                orphaned.add(lost.getLong(i));
            }
        }
        int oldLimit = group.limit;
        group.active.clear();
        group.dark.clear();
        for (int c = 0; c < groups.size(); c++) {
            Group<S> target = groups.get(c);
            LongArrayList order = fill.members.get(c);
            for (int i = 0; i < order.size(); i++) {
                long pos = order.getLong(i);
                target.active.add(pos);
                index.put(pos, target);
            }
            // The members are in place before the type reads its limit; rebalance darkens those over it.
            target.limit = type.limit(target.primary());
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
            for (int c = 1; c < groups.size(); c++) {
                if (before == null) {
                    logic.formed(groups.get(c).primary());
                } else {
                    partChanged(groups.get(c), before);
                }
            }
        }
        if (designated) {
            for (int c = 0; c < groups.size(); c++) {
                updateFormed(groups.get(c));
            }
        }
        mergeTouching(fill, groups);
        groups.clear();
    }

    /** A designated part's {@code changed}: its members against the shared ones {@code before} the split. */
    private void partChanged(Group<S> part, LongOpenHashSet before) {
        LongArrayList added = new LongArrayList();
        LongArrayList removed = new LongArrayList();
        for (LongIterator it = before.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (!part.contains(pos)) {
                removed.add(pos);
            }
        }
        addMissing(part.active, before, added);
        addMissing(part.dark, before, added);
        logic.changed(part.primary(), added, removed);
    }

    private static void addMissing(LongLinkedOpenHashSet set, LongOpenHashSet before, LongArrayList into) {
        for (LongIterator it = set.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (!before.contains(pos)) {
                into.add(pos);
            }
        }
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
            mergePair(rootOf(groups.get(fill.touchComponent.getInt(i))), rootOf(fill.touchGroup.get(i)));
        }
    }

    /** Merges two touching groups into the older; fires the events and asks for a refill if either waited for one. */
    private void mergePair(Group<S> a, Group<S> b) {
        if (a == b || a.cores.isEmpty() || b.cores.isEmpty()) {
            return;
        }
        Group<S> survivor = b.primary().olderThan(a.primary()) ? b : a;
        Group<S> other = survivor == a ? b : a;
        CoreView<S> absorbed = other.primary();
        absorb(survivor, other);
        LongArrayList orphaned = mergeOrphaned;
        orphaned.clear();
        rebalance(survivor, orphaned);
        if (designated) {
            updateFormed(survivor);
        } else {
            logic.merged(survivor.primary(), absorbed);
        }
        recomputeLimit(survivor, orphaned);
        if (!orphaned.isEmpty()) {
            logic.changed(survivor.primary(), NONE, orphaned);
        }
        if (survivor.dirty) {
            refills.add(survivor.primary().pos);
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
     * Across an unloaded block only known members of {@code group} count. The component's member list is the queue.
     */
    private void fill(Group<S> group, long start, Fill<S> fill, int ceiling) {
        int component = fill.members.size();
        LongArrayList out = fill.next();
        fill.component.put(start, component);
        out.add(start);
        for (int head = 0; head < out.size(); head++) {
            long at = out.getLong(head);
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
            }
        }
    }

    private boolean isCore(Group<S> group, long pos, boolean loaded) {
        return loaded ? grid.role(pos) == MemberRole.CORE : group.coreAt(pos) != null;
    }
}
