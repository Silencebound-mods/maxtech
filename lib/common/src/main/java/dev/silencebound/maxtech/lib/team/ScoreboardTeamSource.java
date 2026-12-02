package dev.silencebound.maxtech.lib.team;

import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.api.team.TeamSource;
import dev.silencebound.maxtech.lib.api.team.Teams;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.jspecify.annotations.Nullable;

/**
 * Vanilla scoreboard teams ({@code /team}) as a {@link TeamSource}, used when FTB Teams is absent: a player whose name
 * is on a team is on that team, a player on none is alone. The id follows the team's name ({@link #id}); {@code /team}
 * can change a team's display name but not its name, so a team keeps its id, and a removed team added again under the
 * same name gets its id, and the progress saved under it, back.
 * <p>
 * Vanilla has no team events, so the server scoreboard's dirty listener, run after every scoreboard change, scores
 * included, stands in: it compares each player this source answered for with their last answer, one hash lookup each
 * and no allocation, and passes each whose team differs on as {@link Teams#changed}. A player is found by name among
 * the online players, else in the server's profile cache; one found in neither is alone until they log in, when
 * research looks them up again.
 * <p>
 * Ids and progress follow the team's name, so a team removed and added again under the same name inherits the progress
 * its earlier members saved.
 * <p>
 * Threading: server thread only.
 */
public final class ScoreboardTeamSource implements TeamSource {
    /** Below every team mod's source, so one registered by another mod answers first. */
    static final int PRIORITY = Teams.DEFAULT_PRIORITY - 100;
    /** The one source Lib registers. */
    public static final ScoreboardTeamSource INSTANCE = new ScoreboardTeamSource();
    private static final String NO_TEAM = "";

    /** A player this source answered for: their scoreboard name (null while unknown) and team name ("" for none). */
    private static final class Answer {
        final UUID player;
        @Nullable
        String name;
        String team = NO_TEAM;

        Answer(UUID player) {
            this.player = player;
        }
    }

    private final Object2ObjectOpenHashMap<UUID, Answer> answered = new Object2ObjectOpenHashMap<>();
    /** The same answers, for a walk without an iterator. */
    private final List<Answer> answers = new ArrayList<>();
    private final Object2ObjectOpenHashMap<String, Optional<UUID>> ids = new Object2ObjectOpenHashMap<>();
    private final List<UUID> moved = new ArrayList<>();
    private @Nullable MinecraftServer server;
    private @Nullable Function<UUID, Optional<GameProfile>> profiles;

    private ScoreboardTeamSource() {
    }

    /** The team id of scoreboard team {@code name}: a name-based UUID with the {@code scoreboard:} prefix. */
    public static UUID id(String name) {
        return UUID.nameUUIDFromBytes(("scoreboard:" + name).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Starts answering for {@code server} and listens to its scoreboard; called before its levels load, so lookups
     * while they load already see the teams read with them.
     */
    public void start(MinecraftServer server) {
        stop();
        this.server = server;
        server.getScoreboard().addDirtyListener(() -> scoreboardChanged(server));
    }

    /**
     * Answers profile lookups from {@code lookup} instead of the server's profile cache, which a GameTest server does
     * not have; {@code null} goes back to the cache. For tests.
     */
    public void useProfiles(@Nullable Function<UUID, Optional<GameProfile>> lookup) {
        profiles = lookup;
    }

    /** Forgets the stopped server; every player is alone until the next start. */
    public void stop() {
        server = null;
        answered.clear();
        answers.clear();
        ids.clear();
    }

    @Override
    public Optional<UUID> teamOf(UUID player) {
        MinecraftServer current = server;
        if (current == null) {
            return Optional.empty();
        }
        Answer answer = answered.get(player);
        if (answer == null) {
            answer = new Answer(player);
            answered.put(player, answer);
            answers.add(answer);
        }
        answer.name = nameOf(current, player, answer.name, profiles);
        PlayerTeam team = answer.name == null ? null : current.getScoreboard().getPlayersTeam(answer.name);
        if (team == null) {
            answer.team = NO_TEAM;
            return Optional.empty();
        }
        answer.team = team.getName();
        Optional<UUID> id = ids.get(answer.team);
        if (id == null) {
            id = Optional.of(id(answer.team));
            ids.put(answer.team, id);
        }
        return id;
    }

    private static @Nullable String nameOf(MinecraftServer server, UUID player, @Nullable String known,
            @Nullable Function<UUID, Optional<GameProfile>> override) {
        // Unset on a server that has not created its player list yet.
        PlayerList players = server.getPlayerList();
        ServerPlayer online = players == null ? null : players.getPlayer(player);
        if (online != null) {
            return online.getScoreboardName();
        }
        if (known != null) {
            return known;
        }
        GameProfileCache cache = server.getProfileCache();
        Optional<GameProfile> profile = override != null
                ? override.apply(player)
                : cache == null ? Optional.empty() : cache.get(player);
        return profile.isPresent() ? profile.get().getName() : null;
    }

    private void scoreboardChanged(MinecraftServer from) {
        if (!from.equals(server)) {
            return;
        }
        Scoreboard scoreboard = from.getScoreboard();
        moved.clear();
        for (int i = 0, size = answers.size(); i < size; i++) {
            Answer answer = answers.get(i);
            if (answer.name == null) {
                continue;
            }
            PlayerTeam team = scoreboard.getPlayersTeam(answer.name);
            String now = team == null ? NO_TEAM : team.getName();
            if (!now.equals(answer.team)) {
                answer.team = now;
                moved.add(answer.player);
            }
        }
        if (moved.isEmpty()) {
            return;
        }
        // Listeners may change the scoreboard again, which would reuse the list.
        UUID[] changed = moved.toArray(new UUID[0]);
        moved.clear();
        for (UUID player : changed) {
            Teams.changed(player);
        }
    }
}
