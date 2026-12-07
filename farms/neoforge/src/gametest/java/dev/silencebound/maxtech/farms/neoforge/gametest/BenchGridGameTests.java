package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlockEntity;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchMenu;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchSetting;
import dev.silencebound.maxtech.farms.research.TabCounters;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchAction;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The bench's Research tab (FM3 item 4) through the bench menu: buying a points cell spends the owner's team's points
 * and completes it; a locked cell, a bench cell, a stranger's click and milestones-only mode buy nothing; a bench cell
 * clicked in the grid is selected for the Experiment tab and Clear drops it; the milestone counters, the setting and
 * membership reach the client as data slots.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class BenchGridGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final ResourceLocation SPEED_2 = MaxtechFarms.id("mobs/speed_2");
    private static final ResourceLocation SPEED_3 = MaxtechFarms.id("mobs/speed_3");
    private static final ResourceLocation OUTPUT_2 = MaxtechFarms.id("mobs/output_2");
    private static final ResourceLocation MILESTONE_2 = MaxtechFarms.id("mobs/milestone_2");
    /** Speed II's shipped cost at multiplier 1. */
    private static final long SPEED_2_COST = 200;
    private static final Map<String, Consumer<GameTestHelper>> TREE = Map.of("bench_grid_buys_points_cell",
            BenchGridGameTests::buys, "bench_grid_unavailable_cell_not_bought", BenchGridGameTests::unavailable,
            "bench_grid_bench_cell_selects_and_clears", BenchGridGameTests::selects,
            "bench_grid_counters_reach_the_menu", BenchGridGameTests::counters);
    private static final Map<String, Consumer<GameTestHelper>> MILESTONES = Map
            .of("bench_grid_milestones_mode_buys_nothing", BenchGridGameTests::milestones);

    private BenchGridGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map<String, Consumer<GameTestHelper>> tests : List.of(TREE, MILESTONES)) {
            for (Map.Entry<String, Consumer<GameTestHelper>> test : tests.entrySet()) {
                event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                        MaxtechFarms.id(test.getKey()), test::getValue);
            }
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        register(event, TREE, new FarmsConfigEnvironment("bench_grid_tree", "research.mode", "tree"));
        register(event, MILESTONES, new FarmsConfigEnvironment("bench_grid_milestones", "research.mode", "milestones"));
    }

    private static void register(RegisterGameTestsEvent event, Map<String, Consumer<GameTestHelper>> tests,
            FarmsConfigEnvironment config) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(config.batch()),
                config);
        for (String name : tests.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(
                            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)), new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    /** With its row open and enough points, a member's click buys Speed II for the owner's team once. */
    private static void buys(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        ExperimentBenchMenu menu = menu(helper, player, player.getUUID());
        ResearchState team = team(helper, player.getUUID());
        grant(team, MILESTONE_2);
        Research.addPoints(team, 500);
        helper.assertTrue(menu.member(), "the owner is a member");
        helper.assertTrue(menu.clickMenuButton(player, spend(helper, SPEED_2)), "bought");
        helper.assertTrue(team.completed(SPEED_2), "Speed II is complete");
        helper.assertValueEqual(team.points(), 500 - SPEED_2_COST, "its cost was spent");
        helper.assertFalse(menu.clickMenuButton(player, spend(helper, SPEED_2)), "not bought twice");
        helper.assertValueEqual(team.points(), 500 - SPEED_2_COST, "nothing more spent");
        helper.succeed();
    }

    /**
     * Nothing is bought, and no point spent, for a cell whose row is closed, a cell whose cell above is missing, a
     * bench cell, a team short of points, or a player outside the owner's team.
     */
    private static void unavailable(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        ExperimentBenchMenu menu = menu(helper, player, player.getUUID());
        ResearchState team = team(helper, player.getUUID());
        Research.addPoints(team, 100_000);
        helper.assertFalse(menu.clickMenuButton(player, spend(helper, SPEED_2)), "row II closed");
        grant(team, MILESTONE_2);
        grant(team, MaxtechFarms.id("mobs/milestone_3"));
        helper.assertFalse(menu.clickMenuButton(player, spend(helper, SPEED_3)), "Speed II missing");
        helper.assertFalse(menu.clickMenuButton(player, spend(helper, OUTPUT_2)), "a bench cell has no price");
        helper.assertValueEqual(team.points(), 100_000L, "nothing spent");
        helper.assertFalse(team.completed(SPEED_2) || team.completed(SPEED_3) || team.completed(OUTPUT_2),
                "nothing completed");

        ServerPlayer stranger = RollGameTests.player(helper);
        ExperimentBenchMenu theirs = new ExperimentBenchMenu(2, stranger.getInventory(), bench(helper));
        helper.assertFalse(theirs.member(), "the stranger is told");
        helper.assertFalse(theirs.clickMenuButton(stranger, spend(helper, SPEED_2)), "a stranger cannot buy");
        helper.assertFalse(team.completed(SPEED_2), "not for the owner's team");
        helper.assertFalse(team(helper, stranger.getUUID()).completed(SPEED_2), "nor for their own");

        ServerPlayer poor = RollGameTests.player(helper);
        ExperimentBenchMenu poorMenu = menu(helper, poor, poor.getUUID());
        ResearchState poorTeam = team(helper, poor.getUUID());
        grant(poorTeam, MILESTONE_2);
        Research.addPoints(poorTeam, SPEED_2_COST - 1);
        helper.assertFalse(poorMenu.clickMenuButton(poor, spend(helper, SPEED_2)), "too few points");
        helper.assertValueEqual(poorTeam.points(), SPEED_2_COST - 1, "nothing spent");
        helper.succeed();
    }

    /** A bench cell clicked in the grid is the bench's selection; Clear drops it, and a second Clear does nothing. */
    private static void selects(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        ExperimentBenchMenu menu = menu(helper, player, player.getUUID());
        ExperimentBenchBlockEntity bench = bench(helper);
        int index = index(helper, OUTPUT_2);
        helper.assertTrue(
                menu.clickMenuButton(player, new ResearchAction(ResearchAction.Kind.OPTION, index, 0).encode()),
                "selected");
        helper.assertValueEqual(bench.selected(), Optional.of(OUTPUT_2), "the bench's selection");
        helper.assertValueEqual(menu.selectedIndex(), index, "the data slot the Experiment tab reads");
        helper.assertTrue(menu.clickMenuButton(player, ExperimentBenchMenu.CLEAR), "cleared");
        helper.assertValueEqual(bench.selected(), Optional.<ResourceLocation>empty(), "no selection");
        helper.assertValueEqual(menu.selectedIndex(), -1, "no index");
        helper.assertFalse(menu.clickMenuButton(player, ExperimentBenchMenu.CLEAR), "nothing to clear");
        helper.succeed();
    }

    /**
     * The owner's team's Mobs and Minerals cycles (past the 15 bits of one data slot), mobs and minerals reach the
     * menu's data slots.
     */
    private static void counters(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        UUID owner = UUID.randomUUID();
        ExperimentBenchMenu menu = menu(helper, player, owner);
        ResearchState team = team(helper, owner);
        Research.count(team, TabCounters.MOBS.cyclesCounter(), 70_000);
        for (String mob : List.of("cow", "pig", "zombie")) {
            Research.see(team, TabCounters.MOBS.culturedSet(), ResourceLocation.withDefaultNamespace(mob));
        }
        Research.count(team, TabCounters.MINERALS.cyclesCounter(), 40_000);
        Research.see(team, TabCounters.MINERALS.culturedSet(), MaxtechFarms.id("crystal_seed"));
        helper.assertValueEqual(menu.cycles(), 70_000L, "cycles");
        helper.assertValueEqual(menu.mobs(), 3, "different mobs");
        helper.assertValueEqual(menu.mineralCycles(), 40_000L, "mineral cycles");
        helper.assertValueEqual(menu.minerals(), 1, "different minerals");
        helper.assertValueEqual(menu.setting(), ResearchSetting.TREE, "setting");
        helper.assertFalse(menu.member(), "the viewer is not on the owner's team");
        helper.succeed();
    }

    /** With milestones only, cells cost nothing, so a click spends no points even on a cell Lib calls available. */
    private static void milestones(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        ExperimentBenchMenu menu = menu(helper, player, player.getUUID());
        ResearchState team = team(helper, player.getUUID());
        grant(team, MILESTONE_2);
        Research.addPoints(team, 500);
        helper.assertValueEqual(menu.setting(), ResearchSetting.MILESTONES, "setting");
        helper.assertFalse(menu.clickMenuButton(player, spend(helper, SPEED_2)), "nothing to buy");
        helper.assertValueEqual(team.points(), 500L, "nothing spent");
        helper.succeed();
    }

    private static ExperimentBenchMenu menu(GameTestHelper helper, ServerPlayer player, UUID owner) {
        helper.setBlock(BenchGameTests.BENCH, FarmsContent.EXPERIMENT_BENCH.get());
        ExperimentBenchBlockEntity bench = bench(helper);
        bench.setOwner(owner);
        return new ExperimentBenchMenu(1, player.getInventory(), bench);
    }

    private static ExperimentBenchBlockEntity bench(GameTestHelper helper) {
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, BenchGameTests.BENCH,
                ExperimentBenchBlockEntity.class);
    }

    private static int index(GameTestHelper helper, ResourceLocation id) {
        return Research.data(helper.getLevel().getServer(), FarmsResearch.TREE).index().entry(id).orElseThrow().index();
    }

    private static int spend(GameTestHelper helper, ResourceLocation id) {
        return new ResearchAction(ResearchAction.Kind.SPEND_POINTS, index(helper, id), 0).encode();
    }

    private static ResearchState team(GameTestHelper helper, UUID player) {
        return Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, player);
    }

    private static void grant(ResearchState team, ResourceLocation id) {
        Research.grant(team, id);
    }
}
