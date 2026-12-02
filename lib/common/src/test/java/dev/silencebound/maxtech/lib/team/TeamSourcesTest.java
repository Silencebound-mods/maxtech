package dev.silencebound.maxtech.lib.team;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.team.Teams;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** FTB Teams wins over the scoreboard source, which only joins without it; scoreboard ids by team name. */
class TeamSourcesTest {
    @AfterEach
    void cleanUp() {
        Teams.unregister(ScoreboardTeamSource.INSTANCE);
    }

    @Test
    void ftbTeamsWinsAndTheScoreboardStaysOut() {
        AtomicInteger ftb = new AtomicInteger();
        assertFalse(TeamSources.install(true, ftb::incrementAndGet), "no scoreboard source to start");
        assertEquals(1, ftb.get(), "FTB's setup ran");
        assertFalse(Teams.unregister(ScoreboardTeamSource.INSTANCE), "the scoreboard source is not registered");
    }

    @Test
    void withoutFtbTeamsTheScoreboardIsTheSource() {
        AtomicInteger ftb = new AtomicInteger();
        assertTrue(TeamSources.install(false, ftb::incrementAndGet), "the scoreboard source starts with the server");
        assertEquals(0, ftb.get(), "FTB's classes are never touched");
        assertTrue(Teams.unregister(ScoreboardTeamSource.INSTANCE), "the scoreboard source is registered");
    }

    @Test
    void scoreboardIdsFollowTheTeamName() {
        UUID red = ScoreboardTeamSource.id("red");
        assertEquals(red, ScoreboardTeamSource.id("red"), "stable, so a team added again gets its id back");
        assertNotEquals(red, ScoreboardTeamSource.id("blue"));
        assertEquals(UUID.nameUUIDFromBytes("scoreboard:red".getBytes(StandardCharsets.UTF_8)), red,
                "saved progress is keyed by this scheme, so it must not change");
        assertNotEquals(UUID.nameUUIDFromBytes("OfflinePlayer:red".getBytes(StandardCharsets.UTF_8)), red,
                "never an offline player's UUID of the same name");
    }
}
