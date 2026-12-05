package dev.silencebound.maxtech.farms.neoforge.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlockEntity;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchMenu;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchAction;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * What a pack maker relies on: {@code research.costMultiplier} scales a points cell's price, {@code /maxtech research
 * grant|revoke|reset} work on Farms' tree whatever a cell requires and whatever {@code research.mode} says, and, with
 * KubeJS loaded ({@code -PwithKubeJs=true}), a server script grants a Farms entry and hears its completion. The
 * multiplier on a bench cell, a datapack-disabled entry and the modes are covered by {@code bench_cost_multiplier_*},
 * {@code research_disabled_entry_*}, {@code research_off_*} and {@code research_milestones_*}.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class ResearchPackGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final ResourceLocation SPEED_2 = MaxtechFarms.id("mobs/speed_2");
    private static final ResourceLocation SPEED_3 = MaxtechFarms.id("mobs/speed_3");
    private static final ResourceLocation MILESTONE_2 = MaxtechFarms.id("mobs/milestone_2");
    /** Speed II's shipped cost at multiplier 1. */
    private static final long SPEED_2_COST = 200;
    private static final String FARMER = "kjs_farmer";

    private static final Map<String, Consumer<GameTestHelper>> TREE = Map.of(
            "research_pack_command_grant_ignores_requirements", ResearchPackGameTests::grantIgnoresRequirements,
            "research_pack_command_revoke_and_reset", ResearchPackGameTests::revokeAndReset);
    private static final Map<String, Consumer<GameTestHelper>> SCALED = Map
            .of("research_pack_multiplier_scales_points_cell", ResearchPackGameTests::scaledPoints);
    private static final Map<String, Consumer<GameTestHelper>> OFF = Map.of("research_pack_command_grant_in_off_mode",
            ResearchPackGameTests::grantWhenOff);
    private static final Map<String, Consumer<GameTestHelper>> MILESTONES = Map
            .of("research_pack_command_grant_in_milestones_mode", ResearchPackGameTests::grantInMilestones);
    private static final Map<String, Consumer<GameTestHelper>> KUBEJS = Map
            .of("kubejs_farms_script_grants_and_hears_research", ResearchPackGameTests::kubeJs);

    private ResearchPackGameTests() {
    }

    private static List<Map<String, Consumer<GameTestHelper>>> all() {
        return ModList.get().isLoaded("kubejs")
                ? List.of(TREE, SCALED, OFF, MILESTONES, KUBEJS)
                : List.of(TREE, SCALED, OFF, MILESTONES);
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map<String, Consumer<GameTestHelper>> tests : all()) {
            for (Map.Entry<String, Consumer<GameTestHelper>> test : tests.entrySet()) {
                event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
            }
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        register(event, TREE, new FarmsConfigEnvironment("research_pack_tree", "research.mode", "tree"));
        register(event, SCALED,
                new FarmsConfigEnvironment("research_pack_scaled", "research.mode;research.costMultiplier", "tree;2"));
        register(event, OFF, new FarmsConfigEnvironment("research_pack_off", "research.mode", "off"));
        register(event, MILESTONES,
                new FarmsConfigEnvironment("research_pack_milestones", "research.mode", "milestones"));
        if (ModList.get().isLoaded("kubejs")) {
            register(event, KUBEJS, new FarmsConfigEnvironment("research_pack_kubejs", "research.mode", "tree"));
        }
    }

    private static void register(RegisterGameTestsEvent event, Map<String, Consumer<GameTestHelper>> tests,
            FarmsConfigEnvironment config) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(config.batch()),
                config);
        for (String name : tests.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    /** At multiplier 2 Speed II costs 400: 399 points buy nothing, 400 buy it. */
    private static void scaledPoints(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        helper.setBlock(BenchGameTests.BENCH, FarmsContent.EXPERIMENT_BENCH.get());
        ExperimentBenchBlockEntity bench = GameTestHelpers.getBlockEntity(helper, BenchGameTests.BENCH,
                ExperimentBenchBlockEntity.class);
        bench.setOwner(player.getUUID());
        ExperimentBenchMenu menu = new ExperimentBenchMenu(1, player.getInventory(), bench);
        ResearchState team = team(helper, player.getUUID());
        Research.grant(team, MILESTONE_2);
        int index = Research.data(helper.getLevel().getServer(), FarmsResearch.TREE).index().entry(SPEED_2)
                .orElseThrow().index();
        int spend = new ResearchAction(ResearchAction.Kind.SPEND_POINTS, index, 0).encode();
        Research.addPoints(team, 2 * SPEED_2_COST - 1);
        helper.assertFalse(menu.clickMenuButton(player, spend), "the shipped price is not enough");
        helper.assertFalse(team.completed(SPEED_2), "not bought");
        Research.addPoints(team, 1);
        helper.assertTrue(menu.clickMenuButton(player, spend), "twice the price buys it");
        helper.assertTrue(team.completed(SPEED_2), "bought");
        helper.assertValueEqual(team.points(), 0L, "twice the shipped cost was spent");
        helper.succeed();
    }

    /** Grant completes a cell behind a closed row and a missing cell above, for the named player's team only. */
    private static void grantIgnoresRequirements(GameTestHelper helper) {
        ServerPlayer player = named(helper);
        ServerPlayer other = named(helper);
        try {
            helper.assertFalse(team(helper, player.getUUID()).completed(MILESTONE_2), "row II is closed");
            helper.assertValueEqual(run(helper, grant(player, SPEED_3)), 1, "granted");
            helper.assertTrue(team(helper, player.getUUID()).completed(SPEED_3), "Speed III done without its row");
            helper.assertFalse(team(helper, player.getUUID()).completed(SPEED_2), "the cell above stays open");
            helper.assertFalse(team(helper, other.getUUID()).completed(SPEED_3), "another team has nothing");
            helper.assertValueEqual(run(helper, grant(player, SPEED_3)), 0, "a second grant changes nothing");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
            helper.getLevel().getServer().getPlayerList().remove(other);
        }
        helper.succeed();
    }

    private static void revokeAndReset(GameTestHelper helper) {
        ServerPlayer player = named(helper);
        try {
            ResearchState team = team(helper, player.getUUID());
            String name = player.getScoreboardName();
            run(helper, grant(player, SPEED_3));
            run(helper, grant(player, SPEED_2));
            Research.addPoints(team, 7);
            helper.assertValueEqual(run(helper, "maxtech research revoke " + name + " " + tree() + " " + SPEED_3), 1,
                    "revoked");
            helper.assertFalse(team.completed(SPEED_3), "Speed III is back");
            helper.assertTrue(team.completed(SPEED_2), "Speed II stays");
            helper.assertValueEqual(run(helper, "maxtech research reset " + name + " " + tree()), 1, "reset");
            helper.assertFalse(team.completed(SPEED_2), "everything is cleared");
            helper.assertValueEqual(team.points(), 0L, "with the points");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /**
     * With research off every gate is open, yet a grant still records the completion (a pack may turn research on
     * later).
     */
    private static void grantWhenOff(GameTestHelper helper) {
        grantRecorded(helper);
    }

    private static void grantInMilestones(GameTestHelper helper) {
        grantRecorded(helper);
    }

    private static void grantRecorded(GameTestHelper helper) {
        ServerPlayer player = named(helper);
        try {
            helper.assertValueEqual(run(helper, grant(player, SPEED_3)), 1, "granted");
            helper.assertTrue(team(helper, player.getUUID()).completed(SPEED_3), "recorded in this mode");
            helper.assertValueEqual(
                    run(helper, "maxtech research revoke " + player.getScoreboardName() + " " + tree() + " " + SPEED_3),
                    1, "and taken back");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** A server script runs the grant command and gets {@code researchCompleted} for Farms' tree, once. */
    private static void kubeJs(GameTestHelper helper) {
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper, FARMER);
        try {
            ResearchState team = team(helper, player.getUUID());
            helper.assertFalse(team.completed(SPEED_3), "not yet");
            helper.assertValueEqual(run(helper, "farms_gametest_grant"), 1, "the script's command ran");
            helper.assertTrue(team.completed(SPEED_3), "the script granted Speed III without its row");
            String line = "research:" + SPEED_3 + ":" + team.team();
            helper.assertValueEqual(KubeJsProbe.lines().stream().filter(line::equals).count(), 1L,
                    "heard once: " + line + " in " + KubeJsProbe.lines());
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** A mock player with a name of its own: the commands name players, and earlier tests leave same-named ones. */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static ServerPlayer named(GameTestHelper helper) {
        return GameTestHelpers.makeMockServerPlayerInLevel(helper,
                "pk" + Long.toHexString(UUID.randomUUID().getMostSignificantBits()).substring(0, 8));
    }

    private static String tree() {
        return FarmsResearch.TREE.id().toString();
    }

    private static String grant(ServerPlayer player, ResourceLocation entry) {
        return "maxtech research grant " + player.getScoreboardName() + " " + tree() + " " + entry;
    }

    private static ResearchState team(GameTestHelper helper, UUID player) {
        return Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, player);
    }

    /** Runs {@code command} as the server (permission 4). */
    private static int run(GameTestHelper helper, String command) {
        MinecraftServer server = helper.getLevel().getServer();
        CommandSource quiet = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
            }

            @Override
            public boolean acceptsSuccess() {
                return false;
            }

            @Override
            public boolean acceptsFailure() {
                return false;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        CommandSourceStack source = server.createCommandSourceStack().withSource(quiet);
        try {
            return server.getCommands().getDispatcher().execute(command, source);
        } catch (CommandSyntaxException e) {
            throw new GameTestAssertException(command + ": " + e.getMessage());
        }
    }
}
