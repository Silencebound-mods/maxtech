package dev.silencebound.maxtech.lib.team;

import dev.silencebound.maxtech.lib.api.team.Teams;

/** Picks Lib's team source: FTB Teams when it is installed, else vanilla scoreboard teams, never both. */
public final class TeamSources {
    private TeamSources() {
    }

    /**
     * Runs {@code ftbTeams} (FTB's setup) when {@code ftbTeamsLoaded}, else registers {@link ScoreboardTeamSource};
     * call once during mod construction.
     *
     * @return whether the scoreboard source was registered, so the loader glue starts and stops it with the server
     */
    public static boolean install(boolean ftbTeamsLoaded, Runnable ftbTeams) {
        if (ftbTeamsLoaded) {
            ftbTeams.run();
            return false;
        }
        Teams.register(ScoreboardTeamSource.INSTANCE, ScoreboardTeamSource.PRIORITY);
        return true;
    }
}
