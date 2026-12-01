package dev.silencebound.maxtech.lib.api.research;

import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.A;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.ALPHA;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.BETA;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.OFF;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.OPEN;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.START;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.id;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.team.TeamSource;
import dev.silencebound.maxtech.lib.api.team.Teams;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Gates follow completions and team changes; waiters wake only on their own gate and team. */
class GateTest {
    private static final UUID ALICE = UUID.fromString("a0a0a0a0-0000-4000-8000-00000000000a");
    private static final UUID BOB = UUID.fromString("b0b0b0b0-0000-4000-8000-00000000000b");
    private static final UUID RED = UUID.fromString("00000000-0000-4000-8000-0000000000ed");

    private final ResearchTestTree tree = new ResearchTestTree();
    private final Gate alpha = ResearchTrees.gate(tree.spec, ALPHA);
    private final Gate beta = ResearchTrees.gate(tree.spec, BETA);
    private final FakeSource source = new FakeSource();

    @AfterEach
    void cleanUp() {
        Teams.unregister(source);
        Waiters.clear();
    }

    @Test
    void oneGatePerUnlock() {
        assertSame(alpha, ResearchTrees.gate(tree.spec, ALPHA));
    }

    @Test
    void aGateOpensWhenAGrantingEntryCompletes() {
        ResearchState alice = tree.data.stateOf(ALICE);
        Gate byId = ResearchTrees.gate(tree.spec, A);
        assertFalse(alpha.test(alice));
        assertFalse(byId.test(alice));
        Research.count(alice, "stored", 10);
        assertTrue(alpha.test(alice), "a lists alpha");
        assertTrue(byId.test(alice), "a's own id");
        assertFalse(beta.test(alice));
        assertFalse(alpha.test(tree.data.stateOf(BOB)), "only alice's team");
    }

    @Test
    void openGates() {
        ResearchState alice = tree.data.stateOf(ALICE);
        assertTrue(ResearchTrees.gate(tree.spec, START).test(alice), "a start entry");
        assertTrue(ResearchTrees.gate(tree.spec, OPEN).test(alice), "unlocked by a disabled entry");
        assertTrue(ResearchTrees.gate(tree.spec, OFF).test(alice), "a disabled entry's id");
        assertTrue(ResearchTrees.gate(tree.spec, id("nobody_grants_this")).test(alice));
        tree.mode = ResearchMode.OFF;
        assertTrue(beta.test(alice), "research off");
    }

    @Test
    void aGateFollowsATeamChange() {
        Teams.register(source);
        ResearchState bob = tree.data.stateOf(BOB);
        Research.count(bob, "stored", 10);
        Gate.Cache cache = alpha.cache();
        assertFalse(cache.test(tree.data, ALICE));
        assertFalse(alpha.test(tree.data.stateOf(ALICE)));

        source.teams.put(ALICE, RED);
        source.teams.put(BOB, RED);
        Teams.changed(BOB);
        Teams.changed(ALICE);
        assertSame(tree.data.stateOf(ALICE), tree.data.stateOf(BOB), "one team now");
        assertFalse(alpha.test(tree.data.stateOf(ALICE)), "the new shared team has no progress yet");
        Research.count(tree.data.stateOf(BOB), "stored", 10);
        assertTrue(alpha.test(tree.data.stateOf(ALICE)));
        assertTrue(cache.test(tree.data, ALICE), "the cache sees the change");
    }

    @Test
    void aCacheSeesACompletion() {
        Gate.Cache cache = alpha.cache();
        assertFalse(cache.test(tree.data, ALICE));
        Research.count(tree.data.stateOf(ALICE), "stored", 10);
        assertTrue(cache.test(tree.data, ALICE));
    }

    @Test
    void waitersWakeOnlyOnTheirGateAndTeam() {
        int[] woken = new int[3];
        Owned aliceAlpha = () -> owner(ALICE);
        Owned aliceBeta = () -> owner(ALICE);
        Owned bobAlpha = () -> owner(BOB);
        Waiters.add(alpha, aliceAlpha, () -> woken[0]++);
        Waiters.add(beta, aliceBeta, () -> woken[1]++);
        Waiters.add(alpha, bobAlpha, () -> woken[2]++);
        assertEquals(3, Waiters.count());

        Research.count(tree.data.stateOf(ALICE), "stored", 10);
        assertEquals(List.of(1, 0, 0), List.of(woken[0], woken[1], woken[2]), "a grants alpha, for alice's team");
        assertFalse(Waiters.isWaiting(alpha, aliceAlpha), "a woken waiter leaves");
        assertTrue(Waiters.isWaiting(beta, aliceBeta));

        Research.count(tree.data.stateOf(ALICE), "stored", 10);
        assertEquals(List.of(1, 1, 0), List.of(woken[0], woken[1], woken[2]), "b grants beta");
        Waiters.removeAll(bobAlpha);
        assertEquals(0, Waiters.count());
    }

    @Test
    void aTeamChangeWakesTheMembersWaiters() {
        Teams.register(source);
        int[] woken = new int[2];
        Waiters.add(beta, () -> owner(ALICE), () -> woken[0]++);
        Waiters.add(beta, () -> owner(BOB), () -> woken[1]++);
        source.teams.put(ALICE, RED);
        Teams.changed(ALICE);
        assertEquals(1, woken[0]);
        assertEquals(0, woken[1]);
    }

    private static OwnerRecord owner(UUID player) {
        return new OwnerRecord(player, "", List.of(), true);
    }

    private static final class FakeSource implements TeamSource {
        final Map<UUID, UUID> teams = new HashMap<>();

        @Override
        public Optional<UUID> teamOf(UUID player) {
            return Optional.ofNullable(teams.get(player));
        }
    }
}
