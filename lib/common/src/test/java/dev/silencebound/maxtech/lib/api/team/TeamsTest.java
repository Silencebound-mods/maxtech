package dev.silencebound.maxtech.lib.api.team;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Team ids from sources by precedence, a player alone without one, and change events reaching listeners. */
class TeamsTest {
    private static final UUID ALICE = UUID.fromString("a0a0a0a0-0000-4000-8000-00000000000a");
    private static final UUID BOB = UUID.fromString("b0b0b0b0-0000-4000-8000-00000000000b");
    private static final UUID CAROL = UUID.fromString("c0c0c0c0-0000-3000-8000-00000000000c");
    private static final UUID RED = UUID.fromString("00000000-0000-4000-8000-0000000000ed");
    private static final UUID BLUE = UUID.fromString("00000000-0000-4000-8000-0000000000b1");

    private final List<TeamSource> registered = new ArrayList<>();
    private final List<TeamListener> listeners = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        registered.forEach(Teams::unregister);
        listeners.forEach(Teams::removeListener);
    }

    private FakeSource source(int priority) {
        FakeSource source = new FakeSource();
        Teams.register(source, priority);
        registered.add(source);
        return source;
    }

    @Test
    void withoutASourceAPlayerIsTheirOwnTeam() {
        UUID alice = Teams.teamOf(ALICE);
        assertEquals(alice, Teams.teamOf(ALICE), "stable");
        assertEquals(Teams.soloTeam(ALICE), alice);
        assertNotEquals(ALICE, alice, "a team id is never the player's UUID");
        assertNotEquals(Teams.teamOf(BOB), alice);
        assertFalse(Teams.sameTeam(ALICE, BOB));
        assertTrue(Teams.sharedTeam(ALICE).isEmpty());
        assertEquals(8, alice.version(), "solo ids are version 8, player UUIDs 3 or 4");
        assertEquals(2, alice.variant());
        assertNotEquals(CAROL, Teams.soloTeam(CAROL), "offline-mode players too");
        UUID nil = new UUID(0L, 0L);
        assertEquals(nil, Teams.teamOf(nil), "no player stays no player");
    }

    @Test
    void aSourceGroupsTwoPlayers() {
        FakeSource source = source(Teams.DEFAULT_PRIORITY);
        source.teams.put(ALICE, RED);
        source.teams.put(BOB, RED);
        assertEquals(RED, Teams.teamOf(ALICE));
        assertTrue(Teams.sameTeam(ALICE, BOB));
        assertEquals(Optional.of(RED), Teams.sharedTeam(BOB));
        assertFalse(Teams.sameTeam(ALICE, CAROL), "a player the source does not know is alone");
        assertEquals(Teams.soloTeam(CAROL), Teams.teamOf(CAROL));
    }

    @Test
    void higherPriorityWinsThenRegistrationOrder() {
        FakeSource first = source(Teams.DEFAULT_PRIORITY);
        FakeSource second = source(Teams.DEFAULT_PRIORITY);
        first.teams.put(ALICE, RED);
        second.teams.put(ALICE, BLUE);
        second.teams.put(BOB, BLUE);
        assertEquals(RED, Teams.teamOf(ALICE), "earlier registration at one priority");
        assertEquals(BLUE, Teams.teamOf(BOB), "a source that does not know the player passes on");
        FakeSource high = source(5);
        high.teams.put(ALICE, BLUE);
        assertEquals(BLUE, Teams.teamOf(ALICE), "higher priority, registered later");
        Teams.unregister(high);
        assertEquals(RED, Teams.teamOf(ALICE));
    }

    @Test
    void aChangeReachesListenersWithTheNewTeam() {
        FakeSource source = source(Teams.DEFAULT_PRIORITY);
        source.teams.put(ALICE, RED);
        source.teams.put(BOB, RED);
        List<UUID> heard = new ArrayList<>();
        Map<UUID, UUID> seen = new HashMap<>();
        TeamListener listener = player -> {
            heard.add(player);
            seen.put(player, Teams.teamOf(player));
        };
        Teams.addListener(listener);
        Teams.addListener(listener);
        listeners.add(listener);
        source.teams.remove(BOB);
        Teams.changed(BOB);
        assertEquals(List.of(BOB), heard, "once, though added twice");
        assertEquals(Teams.soloTeam(BOB), seen.get(BOB), "Bob is alone again");
        assertFalse(Teams.sameTeam(ALICE, BOB));
        Teams.removeListener(listener);
        Teams.changed(ALICE);
        assertEquals(List.of(BOB), heard, "removed");
    }

    @Test
    void aThrowingListenerDoesNotStopTheNext() {
        List<UUID> heard = new ArrayList<>();
        TeamListener broken = player -> {
            throw new IllegalStateException("broken listener");
        };
        TeamListener next = heard::add;
        Teams.addListener(broken);
        Teams.addListener(next);
        listeners.add(broken);
        listeners.add(next);
        Teams.changed(ALICE);
        assertEquals(List.of(ALICE), heard);
    }

    private static final class FakeSource implements TeamSource {
        final Map<UUID, UUID> teams = new HashMap<>();

        @Override
        public Optional<UUID> teamOf(UUID player) {
            return Optional.ofNullable(teams.get(player));
        }
    }
}
