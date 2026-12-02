package dev.silencebound.maxtech.lib.multiblock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.multiblock.ConflictRule;
import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.FreeForm;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongLists;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The multiblock engine's rules on a fake grid: join, merge, split, limits, designated conflicts and hand-over. */
class MultiblockIndexTest {
    /** A state the tests tell apart by identity. */
    private static final class State {
    }

    /** Blocks as position sets; everything is loaded unless listed. */
    private static final class Grid implements MultiblockGrid {
        final LongOpenHashSet members = new LongOpenHashSet();
        final LongOpenHashSet cores = new LongOpenHashSet();
        final LongOpenHashSet unloaded = new LongOpenHashSet();

        @Override
        public boolean isLoaded(long pos) {
            return !unloaded.contains(pos);
        }

        @Override
        public MemberRole role(long pos) {
            return cores.contains(pos) ? MemberRole.CORE : members.contains(pos) ? MemberRole.MEMBER : MemberRole.NONE;
        }
    }

    private static final class Events implements MultiblockLogic<State> {
        final List<String> log = new ArrayList<>();

        @Override
        public void formed(Multiblock<State> multiblock) {
            log.add("formed " + x(multiblock.core()));
        }

        @Override
        public void changed(Multiblock<State> multiblock, LongList added, LongList removed) {
            log.add("changed " + x(multiblock.core()) + " +" + added.size() + " -" + removed.size());
        }

        @Override
        public void merged(Multiblock<State> survivor, Multiblock<State> absorbed) {
            log.add("merged " + x(survivor.core()) + " <- " + x(absorbed.core()));
        }

        @Override
        public void split(Multiblock<State> original, List<Multiblock<State>> parts) {
            StringBuilder line = new StringBuilder("split " + x(original.core()) + " ->");
            for (Multiblock<State> part : parts) {
                line.append(' ').append(x(part.core()));
            }
            log.add(line.toString());
        }

        @Override
        public void unformed(Multiblock<State> multiblock) {
            log.add("unformed " + x(multiblock.core()));
        }

        @Override
        public void coreMoved(Multiblock<State> multiblock, long oldCore) {
            log.add("moved " + x(oldCore) + " -> " + x(multiblock.core()));
        }

        @Override
        public void limitChanged(Multiblock<State> multiblock, int oldLimit) {
            log.add("limit " + oldLimit + " -> " + multiblock.limit());
        }
    }

    private final Grid grid = new Grid();
    private final Events events = new Events();
    private int limit = Integer.MAX_VALUE;
    private int ceiling = MultiblockType.DEFAULT_CEILING;
    private long time;

    private static long at(int x) {
        return BlockPos.asLong(x, 64, 0);
    }

    private static long at(int x, int z) {
        return BlockPos.asLong(x, 64, z);
    }

    private static int x(long pos) {
        return BlockPos.getX(pos);
    }

    private MultiblockIndex<State> index(CoreMode mode, ConflictRule conflict) {
        MultiblockType<State> type = FreeForm
                .<State>builder(ResourceLocation.fromNamespaceAndPath("test", "blocks"), state -> MemberRole.NONE)
                .core(mode).conflict(conflict).limit(multiblock -> limit).ceiling(() -> ceiling).logic(events)
                .build(State::new);
        return new MultiblockIndex<>(type, grid);
    }

    private MultiblockIndex<State> elected() {
        return index(CoreMode.ELECTED, ConflictRule.NONE_WORK);
    }

    private void place(MultiblockIndex<State> index, int x) {
        grid.members.add(at(x));
        index.placed(at(x), ++time);
    }

    private void placeCore(MultiblockIndex<State> index, int x) {
        grid.cores.add(at(x));
        index.placed(at(x), ++time);
    }

    private void breakBlock(MultiblockIndex<State> index, int x) {
        grid.members.remove(at(x));
        grid.cores.remove(at(x));
        Multiblock<State> left = index.removed(at(x));
        if (left != null) {
            index.refill(left.core(), ++time);
        }
    }

    private Multiblock<State> get(MultiblockIndex<State> index, int x) {
        Optional<Multiblock<State>> multiblock = index.multiblock(at(x));
        assertTrue(multiblock.isPresent(), "no multiblock at " + x);
        return multiblock.get();
    }

    @Test
    void neighbourJoins() {
        MultiblockIndex<State> index = elected();
        place(index, 0);
        place(index, 1);
        Multiblock<State> multiblock = get(index, 1);
        assertSame(multiblock, get(index, 0));
        assertEquals(at(0), multiblock.core());
        assertEquals(2, multiblock.size());
        assertEquals(List.of("formed 0", "changed 0 +1 -0"), events.log);
        place(index, 5);
        assertEquals(at(5), get(index, 5).core());
    }

    @Test
    void mergeKeepsTheOldest() {
        MultiblockIndex<State> index = elected();
        // The older multiblock sits at the higher position, so only placement time can pick it.
        place(index, 4);
        place(index, 0);
        place(index, 1);
        State older = get(index, 4).state();
        events.log.clear();
        place(index, 2);
        place(index, 3);
        Multiblock<State> merged = get(index, 0);
        assertEquals(at(4), merged.core());
        assertSame(older, merged.state());
        assertEquals(5, merged.size());
        assertSame(merged, get(index, 1));
        assertTrue(events.log.contains("merged 4 <- 0"), events.log.toString());
    }

    @Test
    void breakSplitsIntoParts() {
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 5; x++) {
            place(index, x);
        }
        events.log.clear();
        breakBlock(index, 2);
        Multiblock<State> left = get(index, 0);
        Multiblock<State> right = get(index, 4);
        assertEquals(2, left.size());
        assertEquals(2, right.size());
        assertEquals(at(3), right.core());
        assertTrue(right.formed());
        assertSame(right, get(index, 3));
        assertTrue(events.log.contains("split 0 -> 3"), events.log.toString());
        assertTrue(index.multiblock(at(2)).isEmpty());
    }

    @Test
    void limitDarkensTheRest() {
        limit = 2;
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 4; x++) {
            place(index, x);
        }
        Multiblock<State> multiblock = get(index, 0);
        assertEquals(4, multiblock.size());
        assertEquals(2, multiblock.members().size());
        assertTrue(multiblock.darkMembers().contains(at(2)) && multiblock.darkMembers().contains(at(3)));
        // An active member leaving lights a dark one at once.
        grid.members.remove(at(1));
        index.removed(at(1));
        assertEquals(2, multiblock.members().size());
        assertTrue(multiblock.members().contains(at(2)));
        place(index, 1);
        limit = 4;
        index.updateLimit(at(3));
        assertTrue(events.log.contains("limit 2 -> 4"), events.log.toString());
        assertEquals(4, multiblock.members().size());
        assertTrue(multiblock.darkMembers().isEmpty());
        limit = 1;
        index.updateLimit(at(0));
        assertEquals(1, multiblock.members().size());
        assertEquals(at(0), multiblock.members().iterator().nextLong(), "the core stays active");
    }

    @Test
    void ceilingKeepsBlocksOut() {
        ceiling = 3;
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 4; x++) {
            place(index, x);
        }
        assertEquals(3, get(index, 0).size());
        assertTrue(index.multiblock(at(3)).isEmpty());
        // Room again: the refill takes the block in.
        breakBlock(index, 0);
        assertEquals(3, get(index, 1).size());
        assertTrue(get(index, 3).contains(at(3)));
    }

    @Test
    void designatedConflictStopsBothCores() {
        MultiblockIndex<State> index = index(CoreMode.DESIGNATED, ConflictRule.NONE_WORK);
        place(index, 1);
        assertTrue(index.multiblock(at(1)).isEmpty(), "a part without a core belongs to none");
        placeCore(index, 0);
        assertEquals(2, get(index, 1).size());
        assertTrue(get(index, 1).formed());
        placeCore(index, 2);
        Multiblock<State> first = index.core(at(0)).orElseThrow();
        Multiblock<State> second = index.core(at(2)).orElseThrow();
        assertFalse(first.formed());
        assertFalse(second.formed());
        assertTrue(first.conflict());
        assertEquals(List.of("formed 0", "unformed 0"),
                events.log.stream().filter(e -> !e.startsWith("changed")).toList());
        breakBlock(index, 0);
        assertTrue(second.formed(), "the other core works again");
        assertFalse(second.conflict());
        assertEquals(2, second.size());
    }

    @Test
    void oldestCoreWinsWhenAsked() {
        MultiblockIndex<State> index = index(CoreMode.DESIGNATED, ConflictRule.OLDEST_WINS);
        placeCore(index, 0);
        place(index, 1);
        placeCore(index, 2);
        assertTrue(index.core(at(0)).orElseThrow().formed());
        assertFalse(index.core(at(2)).orElseThrow().formed());
    }

    @Test
    void coresSideBySideAreTwoMultiblocks() {
        MultiblockIndex<State> index = index(CoreMode.DESIGNATED, ConflictRule.NONE_WORK);
        placeCore(index, 0);
        placeCore(index, 1);
        assertTrue(get(index, 0).formed());
        assertTrue(get(index, 1).formed());
        assertEquals(1, get(index, 0).size());
    }

    @Test
    void designatedBreakDropsPartsWithoutACore() {
        MultiblockIndex<State> index = index(CoreMode.DESIGNATED, ConflictRule.NONE_WORK);
        placeCore(index, 0);
        place(index, 1);
        place(index, 2);
        breakBlock(index, 1);
        assertEquals(1, get(index, 0).size());
        assertTrue(index.multiblock(at(2)).isEmpty());
        // A new part bridging again picks the loose part up.
        place(index, 1);
        assertEquals(3, get(index, 0).size());
    }

    @Test
    void brokenElectedCoreHandsOver() {
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 3; x++) {
            place(index, x);
        }
        State state = get(index, 0).state();
        long placedAt = get(index, 0).placedAt();
        events.log.clear();
        breakBlock(index, 0);
        Multiblock<State> multiblock = get(index, 1);
        // The first member in fill order takes over, holding the state and the placed time.
        assertEquals(at(1), multiblock.core());
        assertSame(state, multiblock.state());
        assertEquals(placedAt, multiblock.placedAt());
        assertEquals(2, multiblock.size());
        assertTrue(events.log.contains("moved 0 -> 1"), events.log.toString());
        breakBlock(index, 1);
        assertEquals(at(2), get(index, 2).core());
        breakBlock(index, 2);
        assertTrue(events.log.contains("unformed 2"), events.log.toString());
        assertTrue(index.multiblock(at(2)).isEmpty());
    }

    @Test
    void brokenCoreHandsOverToALoadedMember() {
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 3; x++) {
            place(index, x);
        }
        grid.unloaded.add(at(1));
        events.log.clear();
        breakBlock(index, 0);
        // Member 1 is first in order but unloaded, so its record would never be saved.
        assertEquals(at(2), get(index, 2).core());
        assertTrue(events.log.contains("moved 0 -> 2"), events.log.toString());
    }

    @Test
    void brokenCoreWithNoLoadedMemberLeavesTheIndex() {
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 3; x++) {
            place(index, x);
        }
        grid.unloaded.add(at(1));
        grid.unloaded.add(at(2));
        events.log.clear();
        breakBlock(index, 0);
        assertEquals(0, index.indexed());
        assertTrue(events.log.contains("unformed 0"), events.log.toString());
        assertTrue(index.multiblock(at(1)).isEmpty());
    }

    @Test
    void handOverThenSplitWhenTheCoreBridged() {
        MultiblockIndex<State> index = elected();
        place(index, 1);
        long placedAt = time;
        State state = get(index, 1).state();
        place(index, 0);
        place(index, 2);
        events.log.clear();
        breakBlock(index, 1);
        Multiblock<State> left = get(index, 0);
        Multiblock<State> right = get(index, 2);
        assertNotSame(left, right);
        assertEquals(1, left.size());
        assertEquals(1, right.size());
        // The member first in fill order took the core over with its state; the cut-off one is new.
        assertSame(state, left.state());
        assertEquals(placedAt, left.placedAt());
        assertNotSame(state, right.state());
        assertEquals(time, right.placedAt(), "a split part is placed at the refill");
        assertEquals(List.of("moved 1 -> 0", "changed 0 +0 -1", "changed 0 +0 -1", "split 0 -> 2", "formed 2"),
                events.log);
    }

    @Test
    void unloadedMembersStay() {
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 4; x++) {
            place(index, x);
        }
        grid.unloaded.add(at(2));
        grid.unloaded.add(at(3));
        breakBlock(index, 1);
        // The break cut the line; what is unloaded is not read and forms its own multiblock.
        assertEquals(1, get(index, 0).size());
        assertEquals(2, get(index, 3).size());
        // A refill across an unloaded known member keeps the members behind it.
        MultiblockIndex<State> other = elected();
        grid.unloaded.clear();
        for (int x = 10; x < 14; x++) {
            place(other, x);
        }
        grid.unloaded.add(at(11));
        grid.unloaded.add(at(12));
        other.refill(at(10), ++time);
        assertEquals(4, get(other, 13).size());
    }

    @Test
    void largerAbsorbedSetMovesWithoutLosingMembers() {
        MultiblockIndex<State> index = elected();
        place(index, 0);
        for (int x = 2; x < 8; x++) {
            place(index, x);
        }
        place(index, 1);
        Multiblock<State> merged = get(index, 7);
        assertEquals(at(0), merged.core());
        assertEquals(8, merged.size());
        assertEquals(at(0), merged.members().iterator().nextLong(), "the core comes first");
        for (int x = 0; x < 8; x++) {
            assertSame(merged, get(index, x));
        }
        breakBlock(index, 5);
        assertEquals(5, get(index, 0).size());
        assertEquals(2, get(index, 7).size());
    }

    @Test
    void fillMergesATouchingMultiblockIntoTheOldest() {
        ceiling = 3;
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 3; x++) {
            place(index, x);
        }
        // 3 stays out at the ceiling; 4 forms a multiblock whose fill takes 3 and finds the full one touching.
        place(index, 3);
        assertTrue(index.multiblock(at(3)).isEmpty());
        events.log.clear();
        place(index, 4);
        assertTrue(events.log.contains("merged 0 <- 4"), events.log.toString());
        Multiblock<State> survivor = get(index, 0);
        assertEquals(3, survivor.size());
        assertTrue(index.multiblock(at(4)).isEmpty(), "over the ceiling after the merge");
    }

    @Test
    void threeWayMergeKeepsTheOldest() {
        MultiblockIndex<State> index = elected();
        long[] around = {at(2, 1), at(0, 1), at(1, 0)};
        for (long pos : around) {
            grid.members.add(pos);
            index.placed(pos, ++time);
        }
        State oldest = index.multiblock(around[0]).orElseThrow().state();
        events.log.clear();
        grid.members.add(at(1, 1));
        index.placed(at(1, 1), ++time);
        Multiblock<State> merged = index.multiblock(at(1, 1)).orElseThrow();
        assertEquals(around[0], merged.core());
        assertSame(oldest, merged.state());
        assertEquals(4, merged.size());
        for (long pos : around) {
            assertSame(merged, index.multiblock(pos).orElseThrow());
        }
        assertEquals(2, events.log.stream().filter(e -> e.startsWith("merged 2 <-")).count(), events.log.toString());
    }

    @Test
    void mergeOverTheLimitDarkensTheRest() {
        limit = 2;
        MultiblockIndex<State> index = elected();
        place(index, 0);
        place(index, 1);
        place(index, 3);
        place(index, 4);
        place(index, 2);
        Multiblock<State> merged = get(index, 4);
        assertEquals(5, merged.size());
        assertEquals(2, merged.members().size());
        assertEquals(3, merged.darkMembers().size());
        assertEquals(at(0), merged.members().iterator().nextLong(), "the core stays active");
        assertTrue(merged.members().contains(at(1)), "the survivor's own active members stay active");
    }

    @Test
    void limitIsReadWithTheNewMembers() {
        MultiblockType<State> type = FreeForm
                .<State>builder(ResourceLocation.fromNamespaceAndPath("test", "sized"), state -> MemberRole.NONE)
                .limit(multiblock -> multiblock.size() - 1).logic(events).build(State::new);
        MultiblockIndex<State> index = new MultiblockIndex<>(type, grid);
        place(index, 0);
        place(index, 1);
        place(index, 3);
        place(index, 4);
        // A merge asks for the limit again: 5 members allow 4.
        place(index, 2);
        assertEquals(4, get(index, 0).limit());
        assertTrue(events.log.contains("limit 1 -> 4"), events.log.toString());
        // A split reads it with the members each part keeps, not the ones before.
        breakBlock(index, 2);
        assertEquals(1, get(index, 0).limit());
        assertEquals(1, get(index, 0).members().size());
        assertEquals(1, get(index, 4).limit());
    }

    @Test
    void designatedSplitKeepsEachCore() {
        MultiblockIndex<State> index = index(CoreMode.DESIGNATED, ConflictRule.NONE_WORK);
        placeCore(index, 0);
        place(index, 1);
        place(index, 2);
        place(index, 3);
        placeCore(index, 4);
        Multiblock<State> first = index.core(at(0)).orElseThrow();
        Multiblock<State> second = index.core(at(4)).orElseThrow();
        State secondState = second.state();
        assertTrue(first.conflict());
        events.log.clear();
        breakBlock(index, 2);
        assertTrue(first.formed() && second.formed(), "out of the conflict");
        assertFalse(first.conflict());
        assertEquals(2, first.size());
        assertEquals(2, second.size());
        assertSame(second, get(index, 3));
        assertSame(secondState, second.state());
        assertTrue(events.log.contains("split 0 -> 4"), events.log.toString());
        // The part hears what it lost against the shared members: 0 and 1.
        assertTrue(events.log.contains("changed 4 +0 -2"), events.log.toString());
        assertTrue(events.log.contains("formed 0") && events.log.contains("formed 4"), events.log.toString());
    }

    @Test
    void lastDesignatedCoreTellsItsPartsLeft() {
        MultiblockIndex<State> index = index(CoreMode.DESIGNATED, ConflictRule.NONE_WORK);
        placeCore(index, 0);
        place(index, 1);
        place(index, 2);
        events.log.clear();
        breakBlock(index, 0);
        assertEquals(List.of("unformed 0", "changed 0 +0 -3"), events.log);
        assertEquals(0, index.indexed());
    }

    @Test
    void ceilingBelowTheCoresKeepsTheCores() {
        MultiblockIndex<State> index = index(CoreMode.DESIGNATED, ConflictRule.NONE_WORK);
        placeCore(index, 0);
        place(index, 1);
        placeCore(index, 2);
        ceiling = 1;
        index.updateLimit(at(1));
        assertTrue(index.core(at(0)).isPresent());
        assertTrue(index.core(at(2)).isPresent());
        assertTrue(index.multiblock(at(1)).isEmpty(), "the part leaves first");
    }

    @Test
    void restoreSkipsMembersBrokenWhileAway() {
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 4; x++) {
            place(index, x);
        }
        Multiblock<State> saved = get(index, 0);
        LongArrayList active = new LongArrayList(saved.members());
        State state = saved.state();
        // A fresh level index, as after a reload; 2 broke while the core was unloaded, 3 is in an unloaded chunk.
        MultiblockIndex<State> loaded = elected();
        grid.members.remove(at(2));
        grid.unloaded.add(at(3));
        Multiblock<State> view = loaded.restore(at(0), 1, state, active, LongLists.EMPTY_LIST, saved.limit(), true);
        assertSame(state, view.state());
        assertEquals(3, view.size(), "0, 1 and the unread 3");
        assertFalse(view.contains(at(2)));
        assertTrue(loaded.dirty(at(0)));
        assertEquals(1, loaded.refillCount());
        assertEquals(at(0), loaded.refillAt(0));
        // The refill finds 3 cut off, behind the gap.
        grid.unloaded.clear();
        loaded.refill(at(0), ++time);
        assertEquals(2, get(loaded, 0).size());
        assertEquals(1, get(loaded, 3).size());
    }

    @Test
    void restoreWithoutChangesNeedsNoRefill() {
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 3; x++) {
            place(index, x);
        }
        Multiblock<State> saved = get(index, 0);
        MultiblockIndex<State> loaded = elected();
        events.log.clear();
        loaded.restore(at(0), saved.placedAt(), saved.state(), new LongArrayList(saved.members()),
                new LongArrayList(saved.darkMembers()), saved.limit(), true);
        assertEquals(3, get(loaded, 2).size());
        assertFalse(loaded.dirty(at(0)));
        assertEquals(0, loaded.refillCount());
        assertTrue(events.log.isEmpty(), events.log.toString());
        // A second load of the same core keeps what the index has.
        assertSame(get(loaded, 0),
                loaded.restore(at(0), 99, new State(), LongLists.EMPTY_LIST, LongLists.EMPTY_LIST, 1, true));
    }

    @Test
    void restoreTellsAChangedLimit() {
        MultiblockIndex<State> loaded = elected();
        grid.members.add(at(0));
        grid.members.add(at(1));
        limit = 2;
        Multiblock<State> view = loaded.restore(at(0), 1, new State(), LongArrayList.of(at(0)), LongArrayList.of(at(1)),
                1, true);
        assertEquals(2, view.members().size(), "research while unloaded lit the dark member");
        assertEquals(List.of("limit 1 -> 2"), events.log);
    }

    @Test
    void restoreMergesWithAMultiblockThatTookItsMembers() {
        for (int x = 0; x < 3; x++) {
            grid.members.add(at(x));
        }
        MultiblockIndex<State> loaded = elected();
        // Placed while the core at 0 was unloaded: its fill takes the saved members, the core included.
        time = 10;
        place(loaded, 3);
        assertEquals(4, get(loaded, 0).size());
        State state = new State();
        events.log.clear();
        loaded.restore(at(0), 1, state, LongArrayList.of(at(0), at(1), at(2)), LongLists.EMPTY_LIST, Integer.MAX_VALUE,
                true);
        Multiblock<State> merged = get(loaded, 3);
        assertEquals(at(0), merged.core(), "the older core survives");
        assertSame(state, merged.state());
        assertEquals(4, merged.size());
        assertTrue(events.log.contains("merged 0 <- 3"), events.log.toString());
    }

    @Test
    void unloadTakesTheMultiblockOut() {
        MultiblockIndex<State> index = elected();
        for (int x = 0; x < 3; x++) {
            place(index, x);
        }
        events.log.clear();
        index.unload(at(1));
        assertEquals(3, index.indexed(), "a member's unload changes nothing");
        index.unload(at(0));
        assertEquals(0, index.indexed());
        assertTrue(index.multiblock(at(2)).isEmpty());
        assertTrue(events.log.isEmpty(), events.log.toString());
    }

    @Test
    void unloadedConflictingCoreLeavesTheOtherWorking() {
        MultiblockIndex<State> index = index(CoreMode.DESIGNATED, ConflictRule.NONE_WORK);
        placeCore(index, 0);
        place(index, 1);
        placeCore(index, 2);
        index.unload(at(2));
        Multiblock<State> first = index.core(at(0)).orElseThrow();
        assertTrue(first.formed());
        assertTrue(first.contains(at(2)), "its position stays a part until it loads again");
        assertTrue(index.core(at(2)).isEmpty());
    }

    @Test
    void unloadedConflictingCoreTakesItselfBackWhenPlacedAgain() {
        MultiblockIndex<State> index = index(CoreMode.DESIGNATED, ConflictRule.NONE_WORK);
        placeCore(index, 0);
        place(index, 1);
        placeCore(index, 2);
        index.unload(at(2));
        // A type that saves nothing joins a loaded core through the place hook.
        index.placed(at(2), 5);
        Multiblock<State> second = index.core(at(2)).orElseThrow();
        assertTrue(second.conflict(), "back in the conflict");
        assertFalse(index.core(at(0)).orElseThrow().formed());
        assertEquals(3, second.size());
    }
}
