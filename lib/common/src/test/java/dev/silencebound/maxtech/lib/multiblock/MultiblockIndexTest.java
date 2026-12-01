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
import it.unimi.dsi.fastutil.longs.LongList;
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
        events.log.clear();
        breakBlock(index, 0);
        Multiblock<State> multiblock = get(index, 1);
        assertEquals(at(1), multiblock.core());
        assertSame(state, multiblock.state());
        assertEquals(2, multiblock.size());
        assertTrue(events.log.contains("moved 0 -> 1"), events.log.toString());
        breakBlock(index, 1);
        breakBlock(index, 2);
        assertTrue(events.log.contains("unformed 2"), events.log.toString());
        assertTrue(index.multiblock(at(2)).isEmpty());
    }

    @Test
    void handOverThenSplitWhenTheCoreBridged() {
        MultiblockIndex<State> index = elected();
        place(index, 1);
        place(index, 0);
        place(index, 2);
        breakBlock(index, 1);
        Multiblock<State> left = get(index, 0);
        Multiblock<State> right = get(index, 2);
        assertNotSame(left, right);
        assertEquals(1, left.size());
        assertEquals(1, right.size());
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
}
