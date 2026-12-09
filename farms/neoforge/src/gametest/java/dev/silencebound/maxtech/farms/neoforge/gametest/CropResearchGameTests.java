package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.rack.PlotStatus;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchEntries;
import dev.silencebound.maxtech.farms.research.ResearchGrid;
import dev.silencebound.maxtech.farms.research.TabCounters;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The Crops tab (FM5 item 4): a soil rack plot's successful cycle earns the rack owner's team points per medium tier, a
 * first-culture bonus once per crop or sapling, and moves the Crops counters, which open the tab's rows; Nether plants,
 * the rack's cards and rates and the scan speed on plants wait for the tab's cells, not the Mobs or Minerals tab's;
 * with research off everything grows and nothing is earned. Every cycle succeeds, and every test owns its rack with a
 * fresh player id.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class CropResearchGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    /** Beside the lab tube at {@link RollGameTests#TUBE}, the trays east of it. */
    private static final BlockPos CONTROLLER = new BlockPos(3, 1, 1);
    private static final BlockPos TRAY = new BlockPos(4, 1, 1);
    private static final BlockPos TRAY_2 = new BlockPos(5, 1, 1);
    private static final BlockPos TRAY_3 = new BlockPos(6, 1, 1);
    private static final String ALWAYS = "success.curve;success.maxPercent;research.mode";
    private static final Map<String, Consumer<GameTestHelper>> TREE = Map.ofEntries(
            Map.entry("crops_research_points_per_pass", CropResearchGameTests::perPass),
            Map.entry("crops_research_bonus_once_per_plant", CropResearchGameTests::bonusOnce),
            Map.entry("crops_research_nether_waits_for_containment", CropResearchGameTests::netherGate),
            Map.entry("crops_research_cards_and_rates", CropResearchGameTests::cardsAndRates),
            Map.entry("crops_research_plant_scan_speed", CropResearchGameTests::plantScanSpeed),
            Map.entry("crops_research_tab_in_grid", CropResearchGameTests::tabInGrid));
    /** Milestone targets at 0.01: row II at 20 cycles and 1 plant, row III at 200 cycles and 1 plant. */
    private static final Map<String, Consumer<GameTestHelper>> TREE_CHEAP = Map.of("crops_research_counters_open_row",
            CropResearchGameTests::countersOpenRow);
    private static final Map<String, Consumer<GameTestHelper>> OFF = Map.of("crops_research_off_open",
            CropResearchGameTests::off);
    private static final List<Map<String, Consumer<GameTestHelper>>> ALL = List.of(TREE, TREE_CHEAP, OFF);

    private CropResearchGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map<String, Consumer<GameTestHelper>> tests : ALL) {
            for (Map.Entry<String, Consumer<GameTestHelper>> test : tests.entrySet()) {
                event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
            }
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        register(event, TREE, new FarmsConfigEnvironment("crops_research_tree", ALWAYS, "1=100;100;tree"));
        register(event, TREE_CHEAP, new FarmsConfigEnvironment("crops_research_tree_cheap",
                ALWAYS + ";research.costMultiplier", "1=100;100;tree;0.01"));
        register(event, OFF, new FarmsConfigEnvironment("crops_research_off", ALWAYS, "1=100;100;off"));
    }

    private static void register(RegisterGameTestsEvent event, Map<String, Consumer<GameTestHelper>> tests,
            FarmsConfigEnvironment config) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(config.batch()),
                config);
        for (String name : tests.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 3 * SoilRackGameTests.cropCycle() + 200, 0, true)));
        }
    }

    /**
     * A wheat plot (basic medium) earns its rack owner's team the points per cycle each pass and the bonus with the
     * first; the Crops tab counts each cycle and wheat once, the Mobs and Minerals tabs nothing.
     */
    private static void perPass(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        SoilTrayBlockEntity plot = rack(helper, owner, Blocks.WHEAT);
        long perTier = FarmsServerConfig.researchCropsPointsPerCycle();
        long bonus = FarmsServerConfig.researchCropsFirstCultureBonus();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(plot.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    ResearchState team = team(helper, owner);
                    passNow(helper);
                    helper.assertValueEqual(team.points(), perTier + bonus, "points of the first pass");
                    passNow(helper);
                    passNow(helper);
                    long succeeded = RollGameTests.rolls(helper).succeeded();
                    helper.assertValueEqual(succeeded, 3L, "three cycles");
                    helper.assertValueEqual(team.points(), succeeded * perTier + bonus,
                            "points of every pass, the bonus once");
                    helper.assertValueEqual(team.counter(TabCounters.CROPS.cyclesCounter()), succeeded,
                            "cycles counted");
                    helper.assertValueEqual(team.seen(TabCounters.CROPS.culturedSet()),
                            Set.of(BuiltInRegistries.BLOCK.getKey(Blocks.WHEAT)), "plants cultured");
                    helper.assertValueEqual(team.counter(TabCounters.MOBS.cyclesCounter()), 0L, "no Mobs cycles");
                    helper.assertValueEqual(team.counter(TabCounters.MINERALS.cyclesCounter()), 0L,
                            "no Minerals cycles");
                }).thenSucceed();
    }

    /**
     * Two wheat plots and a carrot plot of one rack earn two bonuses in their first pass, one per plant, and none
     * after.
     */
    private static void bonusOnce(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        SoilTrayBlockEntity wheat = rack(helper, owner, Blocks.WHEAT);
        SoilTrayBlockEntity second = plot(helper, TRAY_2, Blocks.WHEAT);
        SoilTrayBlockEntity carrots = plot(helper, TRAY_3, Blocks.CARROTS);
        long perTier = FarmsServerConfig.researchCropsPointsPerCycle();
        long bonus = FarmsServerConfig.researchCropsFirstCultureBonus();
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(wheat.nextRoll() >= 0, "the wheat's cycle started");
            helper.assertTrue(second.nextRoll() >= 0, "the second wheat's cycle started");
            helper.assertTrue(carrots.nextRoll() >= 0, "the carrots' cycle started");
        }).thenExecute(() -> {
            ResearchState team = team(helper, owner);
            passNow(helper);
            helper.assertValueEqual(team.points(), 3 * perTier + 2 * bonus, "a bonus for each plant");
            helper.assertValueEqual(team.seen(TabCounters.CROPS.culturedSet()), Set
                    .of(BuiltInRegistries.BLOCK.getKey(Blocks.WHEAT), BuiltInRegistries.BLOCK.getKey(Blocks.CARROTS)),
                    "wheat and carrots");
            passNow(helper);
            helper.assertValueEqual(team.points(), 6 * perTier + 2 * bonus, "no bonus the second time");
        }).thenSucceed();
    }

    /**
     * Nether wart in enriched medium waits for the Crops tab's Containment II: the Mobs and Minerals tabs' cells do not
     * open it and nothing is paid; the Crops cell wakes it and it rolls, earning twice the points per cycle.
     */
    private static void netherGate(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.ENRICHED, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        SoilTrayBlockEntity wart = rack(helper, owner, Blocks.NETHER_WART);
        grant(helper, owner, "mobs/containment_2");
        grant(helper, owner, "minerals/containment_2");
        helper.startSequence().thenIdle(SoilRackGameTests.cropCycle() + 20).thenExecute(() -> {
            helper.assertValueEqual(PlotStatus.of(wart), PlotStatus.NEEDS_RESEARCH, "the status");
            helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "no cycle");
            helper.assertValueEqual(hub.storage().tank().amount(), 4000L, "nothing paid");
            grant(helper, owner, "crops/containment_2");
        }).thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() >= 1, "rolls once researched"))
                .thenExecute(() -> {
                    helper.assertValueEqual(PlotStatus.of(wart), PlotStatus.RUNNING, "the status");
                    ResearchState team = team(helper, owner);
                    helper.assertValueEqual(team.points(), 2 * FarmsServerConfig.researchCropsPointsPerCycle()
                            + FarmsServerConfig.researchCropsFirstCultureBonus(), "an enriched plant's points");
                }).thenSucceed();
    }

    /**
     * On a soil rack, speed III and batch I count only with the Crops tab's cells and the Boost rate is refused until
     * Output II; the Mobs and Minerals tabs' cells do not open them. Research is asked once a tick, so each step waits
     * one.
     */
    private static void cardsAndRates(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        rack(helper, owner, Blocks.WHEAT);
        SoilRackControllerBlockEntity controller = SoilRackGameTests.controller(helper, CONTROLLER);
        controller.insertCard(UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 3));
        controller.insertCard(UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        for (String cell : List.of("mobs/speed_2", "mobs/output_2", "minerals/speed_2", "minerals/output_2")) {
            grant(helper, owner, cell);
        }
        helper.startSequence().thenExecuteAfter(1, () -> {
            controller.refreshResearch(helper.getLevel());
            helper.assertValueEqual(controller.lockedCards(), 0b11, "both cards locked with the other tabs' cells");
            helper.assertValueEqual(controller.kills(), 1, "batch I counts nothing");
            helper.assertValueEqual(controller.speedPercent(), 100, "speed III counts nothing");
            helper.assertFalse(controller.mayChooseRate(RateMode.BOOST), "Boost refused");
            controller.setRateMode(RateMode.BOOST);
            helper.assertValueEqual(controller.chosenRate(), RateMode.NORMAL, "Boost not taken");
            grant(helper, owner, "crops/speed_2");
        }).thenExecuteAfter(1, () -> {
            controller.refreshResearch(helper.getLevel());
            helper.assertValueEqual(controller.lockedCards(), 0b10, "speed III counts with Speed II");
            grant(helper, owner, "crops/output_2");
        }).thenExecuteAfter(1, () -> {
            controller.refreshResearch(helper.getLevel());
            helper.assertValueEqual(controller.lockedCards(), 0, "batch I counts with Output II");
            helper.assertValueEqual(controller.kills(), 2, "batch I's rolls");
            controller.setRateMode(RateMode.BOOST);
            helper.assertValueEqual(controller.chosenRate(), RateMode.BOOST, "Boost once researched");
            helper.assertValueEqual(controller.rateMode(), RateMode.BOOST, "the rack boosts");
        }).thenSucceed();
    }

    /** Scan speed on a plant follows the Crops tab's Sampling cells, on a bed the Minerals tab's. */
    private static void plantScanSpeed(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        try {
            UUID owner = player.getUUID();
            SamplerUpgrades.Kind speed = SamplerUpgrades.Kind.SPEED;
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.PLANT), 0,
                    "no scan speed on plants before research");
            grant(helper, owner, "mobs/sampling_2");
            grant(helper, owner, "minerals/sampling_2");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.PLANT), 0,
                    "the other tabs' cells do not count on plants");
            grant(helper, owner, "crops/sampling_2");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.PLANT), 2,
                    "Sampling II on plants");
            grant(helper, owner, "crops/sampling_3");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.PLANT), 3,
                    "Sampling III on plants");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.BED), 2,
                    "beds keep the Minerals cells");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.BOTANY, 1,
                    SamplerUpgrades.Subject.PLANT), 1, "the botany upgrade is free");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** The loaded tree has a Crops tab after Minerals, with every cell and both milestones in place. */
    private static void tabInGrid(GameTestHelper helper) {
        var index = Research.data(helper.getLevel().getServer(), FarmsResearch.TREE).index();
        List<ResearchGrid.Tab> tabs = ResearchGrid.tabs(index);
        helper.assertTrue(tabs.size() >= 3, "three tabs");
        ResearchGrid.Tab crops = tabs.get(2);
        helper.assertValueEqual(crops.name(), ResearchEntries.CROPS, "the third tab");
        for (int row = 0; row < ResearchGrid.ROWS; row++) {
            for (int column = 0; column < ResearchGrid.COLUMNS; column++) {
                helper.assertTrue(crops.cell(row, column) >= 0, "cell " + row + "/" + column);
            }
        }
        helper.assertTrue(crops.milestone(1) >= 0 && crops.milestone(2) >= 0, "rows II and III have milestones");
        helper.succeed();
    }

    /**
     * Twenty wheat cycles (2000 at 0.01) open row II of the Crops tab, not the other tabs'; row III needs more.
     */
    private static void countersOpenRow(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        SoilTrayBlockEntity plot = rack(helper, owner, Blocks.WHEAT);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(plot.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    ResearchState team = team(helper, owner);
                    for (int i = 0; i < 19; i++) {
                        passNow(helper);
                    }
                    helper.assertValueEqual(team.counter(TabCounters.CROPS.cyclesCounter()), 19L, "19 cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.CROPS, 2)),
                            "row II after 19 cycles");
                    passNow(helper);
                    helper.assertTrue(team.completed(FarmsGate.milestone(ResearchEntries.CROPS, 2)),
                            "row II after 20 cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.CROPS, 3)),
                            "row III needs 200 cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.MINERALS, 2)),
                            "the Minerals tab's row stays closed");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.MOBS, 2)),
                            "the Mobs tab's row stays closed");
                }).thenSucceed();
    }

    /**
     * With research off nether wart grows without its cell, the rack takes Boost, and nothing is earned or counted; the
     * Crops tab shows as open as every other tab does.
     */
    private static void off(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.ENRICHED, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        SoilTrayBlockEntity wart = rack(helper, owner, Blocks.NETHER_WART);
        SoilRackControllerBlockEntity controller = SoilRackGameTests.controller(helper, CONTROLLER);
        controller.setRateMode(RateMode.BOOST);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(wart.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(controller.chosenRate(), RateMode.BOOST, "Boost taken");
                    passNow(helper);
                    helper.assertTrue(RollGameTests.rolls(helper).succeeded() >= 1, "the wart's cycle");
                    ResearchState team = team(helper, owner);
                    helper.assertValueEqual(team.points(), 0L, "no points");
                    helper.assertValueEqual(team.counter(TabCounters.CROPS.cyclesCounter()), 0L, "no cycles");
                    helper.assertTrue(team.seen(TabCounters.CROPS.culturedSet()).isEmpty(), "no plants");
                }).thenSucceed();
    }

    /** A rack of one {@code plant} plot at {@link #TRAY} whose controller {@code owner} owns. */
    private static SoilTrayBlockEntity rack(GameTestHelper helper, UUID owner, Block plant) {
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        SoilRackGameTests.controller(helper, CONTROLLER).setOwner(GelVat.ownedBy(owner));
        return plot(helper, TRAY, plant);
    }

    /** A shelf unit at {@code pos} beside the rack, growing {@code plant}. */
    private static SoilTrayBlockEntity plot(GameTestHelper helper, BlockPos pos, Block plant) {
        RackUnits.place(helper, pos);
        return SoilRackGameTests.withPlant(SoilRackGameTests.tray(helper, pos), plant, SpecimenKind.CROP);
    }

    private static ResearchState team(GameTestHelper helper, UUID owner) {
        return Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, owner);
    }

    private static void grant(GameTestHelper helper, UUID owner, String entry) {
        helper.assertValueEqual(Research.grant(team(helper, owner), MaxtechFarms.id(entry)), Research.Result.DONE,
                "granting " + entry);
    }

    /** Runs one pass of the lab now with every plot due. */
    private static void passNow(GameTestHelper helper) {
        RollGameTests.rolls(helper).setNextRolls(helper.getLevel().getGameTime());
        RollGameTests.rolls(helper).runNow(helper.getLevel().getGameTime());
    }
}
