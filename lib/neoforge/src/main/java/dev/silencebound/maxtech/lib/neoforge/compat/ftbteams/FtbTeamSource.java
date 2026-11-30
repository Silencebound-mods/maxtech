package dev.silencebound.maxtech.lib.neoforge.compat.ftbteams;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.event.PlayerChangedTeamEvent;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import dev.silencebound.maxtech.lib.api.team.TeamSource;
import dev.silencebound.maxtech.lib.api.team.Teams;
import java.util.Optional;
import java.util.UUID;

/**
 * FTB Teams as a {@link TeamSource}: a player in a party or server team is on that team, by its FTB id; a player in
 * their own FTB player team (whose id is the player's UUID) is on no shared team. FTB moves the player before it fires
 * {@code PLAYER_CHANGED} (join, leave, kick, a party disbanded), which this source passes on as {@link Teams#changed}.
 * Before FTB's team manager loads (it loads before the levels) every player is alone.
 */
final class FtbTeamSource implements TeamSource {
    private FtbTeamSource() {
    }

    /** Registers the source and its change listener; call only when {@code ftbteams} is loaded. */
    static void init() {
        Teams.register(new FtbTeamSource());
        TeamEvent.PLAYER_CHANGED.register(FtbTeamSource::playerChanged);
    }

    private static void playerChanged(PlayerChangedTeamEvent event) {
        Teams.changed(event.getPlayerId());
    }

    @Override
    public Optional<UUID> teamOf(UUID player) {
        FTBTeamsAPI.API api = FTBTeamsAPI.api();
        if (!api.isManagerLoaded()) {
            return Optional.empty();
        }
        Optional<Team> team = api.getManager().getTeamForPlayerID(player);
        if (team.isEmpty() || team.get().isPlayerTeam()) {
            return Optional.empty();
        }
        return Optional.of(team.get().getId());
    }
}
