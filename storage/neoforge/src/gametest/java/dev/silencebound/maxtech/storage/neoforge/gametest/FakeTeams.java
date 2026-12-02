package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.team.TeamSource;
import dev.silencebound.maxtech.lib.api.team.Teams;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A fake team mod for GameTests, as Lib's {@link TeamSource}: players put on a team here are on it for every MaxTech
 * team check (research, logic budgets, caps), players not in it are alone. Installed once for the whole run and asked
 * only for the players a test puts in, so tests beside it see no team mod.
 */
final class FakeTeams {
    private static final Map<UUID, UUID> TEAMS = new ConcurrentHashMap<>();
    /** How often the source was asked, per player. */
    static final Map<UUID, Integer> LOOKUPS = new ConcurrentHashMap<>();
    private static final AtomicBoolean INSTALLED = new AtomicBoolean();
    private static final TeamSource SOURCE = player -> {
        LOOKUPS.merge(player, 1, Integer::sum);
        return Optional.ofNullable(TEAMS.get(player));
    };

    private FakeTeams() {
    }

    /** Puts {@code player} on {@code team} and tells Lib, as a team mod does. Server thread. */
    static void join(UUID player, UUID team) {
        install();
        TEAMS.put(player, team);
        Teams.changed(player);
    }

    /** Takes {@code player} off their team and tells Lib. Server thread. */
    static void leave(UUID player) {
        install();
        if (TEAMS.remove(player) != null) {
            Teams.changed(player);
        }
    }

    private static void install() {
        if (INSTALLED.compareAndSet(false, true)) {
            Teams.register(SOURCE);
        }
    }
}
