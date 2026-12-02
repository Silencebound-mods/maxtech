package dev.silencebound.maxtech.lib.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.team.TeamListener;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.team.ScoreboardTeamSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Vanilla scoreboard teams as Lib teams (no FTB Teams in GameTests): players on one {@code /team} share research,
 * leaving takes a player back to their own progress, and joins, leaves and removed teams reach research by the
 * scoreboard's own changes, with no {@code Teams.changed} call from the test. Uses {@link ResearchGameTests}' tree.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class ScoreboardTeamGameTests {
    private static final String[] NAMES = {"team_scoreboard_shared_unlock", "team_scoreboard_leave_and_rejoin",
            "team_scoreboard_rename_and_remove", "team_scoreboard_profile_cache", "team_scoreboard_unknown_until_login",
            "team_scoreboard_stop_and_start"};
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);

    static {
        FUNCTIONS.register(NAMES[0], () -> ScoreboardTeamGameTests::sharedUnlock);
        FUNCTIONS.register(NAMES[1], () -> ScoreboardTeamGameTests::leaveAndRejoin);
        FUNCTIONS.register(NAMES[2], () -> ScoreboardTeamGameTests::renameAndRemove);
        FUNCTIONS.register(NAMES[3], () -> ScoreboardTeamGameTests::profileCache);
        FUNCTIONS.register(NAMES[4], () -> ScoreboardTeamGameTests::unknownUntilLogin);
        FUNCTIONS.register(NAMES[5], () -> ScoreboardTeamGameTests::stopAndStart);
    }

    private ScoreboardTeamGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("team_scoreboard"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, LibGameTests.EMPTY_STRUCTURE, 20, 0, true)));
        }
    }

    /** Two online players, a fresh team and a listener recording team changes; cleaned up by {@link #close}. */
    private static final class Fixture implements TeamListener {
        final ServerLevel level;
        final MinecraftServer server;
        final Scoreboard scoreboard;
        final ServerPlayer a;
        final ServerPlayer b;
        final String teamName = unique();
        final List<UUID> changed = new ArrayList<>();

        Fixture(GameTestHelper helper) {
            level = helper.getLevel();
            server = level.getServer();
            scoreboard = server.getScoreboard();
            a = GameTestHelpers.makeMockServerPlayerInLevel(helper, unique());
            b = GameTestHelpers.makeMockServerPlayerInLevel(helper, unique());
            Teams.addListener(this);
        }

        private static String unique() {
            return "tsb_" + UUID.randomUUID().toString().substring(0, 8);
        }

        @Override
        public void teamChanged(UUID player) {
            changed.add(player);
        }

        /** Stands in for the profile cache, which a GameTest server lacks; filled by {@link #cache}. */
        final Map<UUID, GameProfile> profiles = new HashMap<>();

        void cache(GameProfile profile) {
            profiles.put(profile.getId(), profile);
            ScoreboardTeamSource.INSTANCE.useProfiles(id -> Optional.ofNullable(profiles.get(id)));
        }

        PlayerTeam addTeam() {
            return scoreboard.addPlayerTeam(teamName);
        }

        void join(ServerPlayer player, PlayerTeam to) {
            scoreboard.addPlayerToTeam(player.getScoreboardName(), to);
        }

        ResearchState state(ServerPlayer player) {
            return Research.team(server, ResearchGameTests.TREE, player.getUUID());
        }

        boolean alphaOpen(ServerPlayer player) {
            return ResearchTrees.gate(ResearchGameTests.TREE, ResearchGameTests.ALPHA).test(level,
                    OwnerRecord.of(player));
        }

        void close() {
            ScoreboardTeamSource.INSTANCE.useProfiles(null);
            Teams.removeListener(this);
            PlayerTeam current = scoreboard.getPlayerTeam(teamName);
            if (current != null) {
                scoreboard.removePlayerTeam(current);
            }
            server.getPlayerList().remove(a);
            server.getPlayerList().remove(b);
        }
    }

    private static void sharedUnlock(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            // Looked up alone first, so research has remembered each player's own team.
            helper.assertFalse(f.state(f.a) == f.state(f.b), "two players alone");
            PlayerTeam team = f.addTeam();
            f.join(f.a, team);
            f.join(f.b, team);
            helper.assertTrue(f.changed.contains(f.a.getUUID()) && f.changed.contains(f.b.getUUID()),
                    "joining reaches the team listeners");
            UUID id = ScoreboardTeamSource.id(f.teamName);
            helper.assertValueEqual(Teams.teamOf(f.a.getUUID()), id, "the team id follows its name");
            helper.assertValueEqual(Teams.teamOf(f.b.getUUID()), id, "both on it");
            helper.assertTrue(f.state(f.a) == f.state(f.b), "one research state for the team");
            Research.grant(f.state(f.a), ResearchGameTests.ALPHA_ENTRY);
            helper.assertTrue(f.alphaOpen(f.b), "a's unlock opens for b's machines");
        } finally {
            f.close();
        }
        helper.succeed();
    }

    private static void leaveAndRejoin(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            // Points another mod's login advancement gave b are b's own too.
            long own = f.state(f.b).points();
            Research.addPoints(f.state(f.b), 3);
            PlayerTeam team = f.addTeam();
            f.join(f.a, team);
            f.join(f.b, team);
            Research.grant(f.state(f.a), ResearchGameTests.ALPHA_ENTRY);
            helper.assertTrue(f.alphaOpen(f.b), "shared while on the team");
            helper.assertValueEqual(f.state(f.b).points(), 0L, "the team's points, not b's own");
            f.changed.clear();
            f.scoreboard.removePlayerFromTeam(f.b.getScoreboardName(), team);
            helper.assertTrue(f.changed.contains(f.b.getUUID()), "leaving reaches the team listeners");
            helper.assertFalse(f.changed.contains(f.a.getUUID()), "a stayed");
            helper.assertValueEqual(f.state(f.b).team(), Teams.soloTeam(f.b.getUUID()), "b is alone again");
            helper.assertFalse(f.alphaOpen(f.b), "the team's unlock stays with the team");
            helper.assertValueEqual(f.state(f.b).points(), own + 3L, "b's own progress is back");
            helper.assertTrue(f.alphaOpen(f.a), "a keeps the team's progress");
            f.join(f.b, team);
            helper.assertTrue(f.alphaOpen(f.b), "rejoining shares it again");
        } finally {
            f.close();
        }
        helper.succeed();
    }

    private static void renameAndRemove(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            PlayerTeam team = f.addTeam();
            f.join(f.a, team);
            f.join(f.b, team);
            Research.grant(f.state(f.a), ResearchGameTests.ALPHA_ENTRY);
            f.changed.clear();
            team.setDisplayName(Component.literal("Renamed"));
            helper.assertTrue(f.changed.isEmpty(), "a new display name is no team change");
            Objective objective = f.scoreboard.addObjective(f.teamName, ObjectiveCriteria.DUMMY, Component.literal("t"),
                    ObjectiveCriteria.RenderType.INTEGER, false, null);
            try {
                f.scoreboard.getOrCreatePlayerScore(f.a, objective).set(5);
                f.scoreboard.getOrCreatePlayerScore(f.b, objective).add(2);
            } finally {
                f.scoreboard.removeObjective(objective);
            }
            helper.assertTrue(f.changed.isEmpty(), "a score change is no team change");
            helper.assertValueEqual(Teams.teamOf(f.a.getUUID()), ScoreboardTeamSource.id(f.teamName),
                    "the id follows the name, not the display name");
            f.scoreboard.removePlayerTeam(team);
            helper.assertTrue(f.changed.contains(f.a.getUUID()) && f.changed.contains(f.b.getUUID()),
                    "removing the team reaches the listeners for each member");
            helper.assertFalse(f.alphaOpen(f.a) || f.alphaOpen(f.b), "both alone, without the team's unlock");
            f.join(f.a, f.addTeam());
            helper.assertTrue(f.alphaOpen(f.a), "a team added again under its name has its progress back");
            helper.assertFalse(f.alphaOpen(f.b), "only for its members");
        } finally {
            f.close();
        }
        helper.succeed();
    }

    /** A player who is offline, known only from the profile cache, is found by name there. */
    private static void profileCache(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            UUID offline = UUID.randomUUID();
            String name = Fixture.unique();
            f.cache(new GameProfile(offline, name));
            helper.assertValueEqual(Teams.teamOf(offline), Teams.soloTeam(offline), "alone before any team");
            PlayerTeam team = f.addTeam();
            f.scoreboard.addPlayerToTeam(name, team);
            helper.assertTrue(f.changed.contains(offline), "joining reaches the listeners for an offline player");
            helper.assertValueEqual(Teams.teamOf(offline), ScoreboardTeamSource.id(f.teamName),
                    "found through the profile cache");
        } finally {
            f.close();
        }
        helper.succeed();
    }

    /** A player the server has never seen is alone, and found once their profile is cached, as at login. */
    private static void unknownUntilLogin(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            UUID later = UUID.randomUUID();
            String name = Fixture.unique();
            PlayerTeam team = f.addTeam();
            f.scoreboard.addPlayerToTeam(name, team);
            helper.assertValueEqual(Teams.teamOf(later), Teams.soloTeam(later), "alone while unknown");
            f.cache(new GameProfile(later, name));
            helper.assertValueEqual(Teams.teamOf(later), ScoreboardTeamSource.id(f.teamName),
                    "on the team once the profile is known");
        } finally {
            f.close();
        }
        helper.succeed();
    }

    /** After stop() everyone is alone; start() answers again and reports changes once. */
    private static void stopAndStart(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            PlayerTeam team = f.addTeam();
            f.join(f.a, team);
            f.join(f.b, team);
            helper.assertValueEqual(Teams.teamOf(f.a.getUUID()), ScoreboardTeamSource.id(f.teamName), "on the team");
            ScoreboardTeamSource.INSTANCE.stop();
            helper.assertValueEqual(Teams.teamOf(f.a.getUUID()), Teams.soloTeam(f.a.getUUID()), "alone while stopped");
            ScoreboardTeamSource.INSTANCE.start(f.server);
            helper.assertValueEqual(Teams.teamOf(f.a.getUUID()), ScoreboardTeamSource.id(f.teamName),
                    "on the team again after start");
            helper.assertValueEqual(Teams.teamOf(f.b.getUUID()), ScoreboardTeamSource.id(f.teamName), "b too");
            f.changed.clear();
            f.scoreboard.removePlayerFromTeam(f.b.getScoreboardName(), team);
            int count = 0;
            for (UUID id : f.changed) {
                if (id.equals(f.b.getUUID())) {
                    count++;
                }
            }
            helper.assertValueEqual(count, 1, "one change for b, not one per start");
        } finally {
            ScoreboardTeamSource.INSTANCE.start(f.server);
            f.close();
        }
        helper.succeed();
    }
}
