package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchEntries;
import dev.silencebound.maxtech.farms.research.ResearchGrid;
import dev.silencebound.maxtech.farms.research.TabCounters;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallStatus;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The Animals tab (FM6 item 4): a stall's successful cycle earns the row owner's team points per medium tier, a
 * first-culture bonus once per animal, and moves the Animals counters, which open the tab's rows; a tool card's
 * product, an enriched medium, the row's cards and rates and the scan speed on animals wait for the tab's cells; with
 * research off everything runs and nothing is earned. Every cycle succeeds, and every test owns its row with a fresh
 * player id.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class AnimalResearchGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final int CYCLE = 100;
    private static final String ALWAYS = "success.curve;success.maxPercent;animals.cycleTicks;research.mode";
    private static final String VALUES = "1=100;100;" + CYCLE;
    private static final Map<String, Consumer<GameTestHelper>> TREE = Map.ofEntries(
            Map.entry("animals_research_points_per_pass", AnimalResearchGameTests::perPass),
            Map.entry("animals_research_bonus_once_per_animal", AnimalResearchGameTests::bonusOnce),
            Map.entry("animals_research_tool_card_waits_for_products", AnimalResearchGameTests::toolCardGate),
            Map.entry("animals_research_enriched_waits_for_output", AnimalResearchGameTests::enrichedGate),
            Map.entry("animals_research_cards_and_rates", AnimalResearchGameTests::cardsAndRates),
            Map.entry("animals_research_animal_scan_speed", AnimalResearchGameTests::animalScanSpeed),
            Map.entry("animals_research_tab_in_grid", AnimalResearchGameTests::tabInGrid));
    /** Milestone targets at 0.01: row II at 10 cycles and 1 animal, row III at 100 cycles and 1 animal. */
    private static final Map<String, Consumer<GameTestHelper>> TREE_CHEAP = Map.of("animals_research_counters_open_row",
            AnimalResearchGameTests::countersOpenRow);
    private static final Map<String, Consumer<GameTestHelper>> OFF = Map.of("animals_research_off_open",
            AnimalResearchGameTests::off);
    private static final List<Map<String, Consumer<GameTestHelper>>> ALL = List.of(TREE, TREE_CHEAP, OFF);

    private AnimalResearchGameTests() {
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
        register(event, TREE, new FarmsConfigEnvironment("animals_research_tree", ALWAYS, VALUES + ";tree"));
        register(event, TREE_CHEAP, new FarmsConfigEnvironment("animals_research_tree_cheap",
                ALWAYS + ";research.costMultiplier", VALUES + ";tree;0.01"));
        register(event, OFF, new FarmsConfigEnvironment("animals_research_off", ALWAYS, VALUES + ";off"));
    }

    private static void register(RegisterGameTestsEvent event, Map<String, Consumer<GameTestHelper>> tests,
            FarmsConfigEnvironment config) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(config.batch()),
                config);
        for (String name : tests.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 20 * CYCLE + 200, 0, true)));
        }
    }

    /**
     * A cow's stall earns its row owner's team the points per cycle each pass and the bonus with the first; the Animals
     * tab counts each cycle and the cow once, the other tabs nothing.
     */
    private static void perPass(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        StallBlockEntity stall = row(helper, owner, EntityType.COW);
        long perTier = FarmsServerConfig.researchAnimalsPointsPerCycle();
        long bonus = FarmsServerConfig.researchAnimalsFirstCultureBonus();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(stall.nextRoll() >= 0, "a cycle started"))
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
                    helper.assertValueEqual(team.counter(TabCounters.ANIMALS.cyclesCounter()), succeeded,
                            "cycles counted");
                    helper.assertValueEqual(team.seen(TabCounters.ANIMALS.culturedSet()),
                            Set.of(BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.COW)), "animals cultured");
                    helper.assertValueEqual(team.counter(TabCounters.MOBS.cyclesCounter()), 0L, "no Mobs cycles");
                    helper.assertValueEqual(team.counter(TabCounters.CROPS.cyclesCounter()), 0L, "no Crops cycles");
                }).thenSucceed();
    }

    /** A cow and then a sheep in the same stall earn a bonus each, once; the cow again earns none. */
    private static void bonusOnce(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        StallBlockEntity stall = row(helper, owner, EntityType.COW);
        long perTier = FarmsServerConfig.researchAnimalsPointsPerCycle();
        long bonus = FarmsServerConfig.researchAnimalsFirstCultureBonus();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(stall.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    ResearchState team = team(helper, owner);
                    passNow(helper);
                    helper.assertValueEqual(team.points(), perTier + bonus, "the cow's bonus");
                    stall.setSpecimen(StallRowGameTests.animal(EntityType.SHEEP, null));
                }).thenWaitUntil(() -> helper.assertTrue(stall.nextRoll() >= 0, "the sheep's cycle started"))
                .thenExecute(() -> {
                    ResearchState team = team(helper, owner);
                    passNow(helper);
                    helper.assertValueEqual(team.points(), 2 * perTier + 2 * bonus, "the sheep's bonus");
                    stall.setSpecimen(StallRowGameTests.animal(EntityType.COW, null));
                }).thenWaitUntil(() -> helper.assertTrue(stall.nextRoll() >= 0, "the cow's second cycle started"))
                .thenExecute(() -> {
                    ResearchState team = team(helper, owner);
                    passNow(helper);
                    helper.assertValueEqual(team.points(), 3 * perTier + 2 * bonus, "no bonus for the cow again");
                    helper.assertValueEqual(team.seen(TabCounters.ANIMALS.culturedSet()),
                            Set.of(BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.COW),
                                    BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.SHEEP)),
                            "cow and sheep");
                }).thenSucceed();
    }

    /**
     * A cow with the bucket card gives milk only once the Products tab's tier II is researched: the Mobs, Minerals and
     * Crops tabs' cells do not unlock it, the card is marked locked and the cycle gives loot only.
     */
    private static void toolCardGate(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        StallBlockEntity stall = row(helper, owner, EntityType.COW);
        StallRowControllerBlockEntity row = StallRowGameTests.controller(helper, CONTROLLER);
        helper.assertTrue(row.insertToolCard(StallRowGameTests.card(ToolCardItem.Kind.BUCKET)), "the card went in");
        for (String cell : List.of("mobs/output_2", "minerals/output_2", "crops/output_2")) {
            grant(helper, owner, cell);
        }
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(stall.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    row.refreshResearch(helper.getLevel());
                    helper.assertValueEqual(row.lockedToolCards(), 1, "the bucket card is locked");
                    passNow(helper);
                    helper.assertValueEqual(row.tank(0).amount() + row.tank(1).amount(), 0L, "no milk");
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "the loot still comes");
                    grant(helper, owner, "animals/products_2");
                }).thenExecuteAfter(1, () -> row.refreshResearch(helper.getLevel())).thenExecute(() -> {
                    helper.assertValueEqual(row.lockedToolCards(), 0, "the bucket card counts");
                    stall.setSpecimen(StallRowGameTests.animal(EntityType.COW, null));
                }).thenWaitUntil(() -> helper.assertTrue(stall.nextRoll() >= 0, "the next cycle started"))
                .thenExecute(() -> {
                    passNow(helper);
                    helper.assertValueEqual(row.tank(0).amount(), 1000L, "milk once researched");
                }).thenSucceed();
    }

    /**
     * A strider needs enriched medium and the Output tier II cell: the other tabs' enriched cells do not open it, it
     * idles with the research status and pays nothing; the cell wakes it and it earns twice the points per cycle.
     */
    private static void enrichedGate(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.ENRICHED, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        StallBlockEntity stall = row(helper, owner, EntityType.STRIDER);
        grant(helper, owner, "mobs/containment_2");
        grant(helper, owner, "minerals/containment_2");
        grant(helper, owner, "crops/containment_2");
        helper.startSequence().thenIdle(CYCLE + 20).thenExecute(() -> {
            helper.assertValueEqual(StallStatus.of(stall), StallStatus.NEEDS_RESEARCH, "the status");
            helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "no cycle");
            helper.assertValueEqual(hub.storage().tank().amount(), 4000L, "nothing paid");
            grant(helper, owner, "animals/output_2");
        }).thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() >= 1, "rolls once researched"))
                .thenExecute(() -> {
                    helper.assertValueEqual(StallStatus.of(stall), StallStatus.RUNNING, "the status");
                    helper.assertValueEqual(team(helper, owner).points(),
                            2 * FarmsServerConfig.researchAnimalsPointsPerCycle()
                                    + FarmsServerConfig.researchAnimalsFirstCultureBonus(),
                            "an enriched animal's points");
                }).thenSucceed();
    }

    /**
     * On a stall row, speed III and batch I count only with the Animals tab's cells and the Boost rate is refused until
     * Output II; the other tabs' cells do not open them.
     */
    private static void cardsAndRates(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        row(helper, owner, EntityType.COW);
        StallRowControllerBlockEntity controller = StallRowGameTests.controller(helper, CONTROLLER);
        controller.insertCard(UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 3));
        controller.insertCard(UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        for (String cell : List.of("mobs/speed_2", "mobs/output_2", "minerals/speed_2", "minerals/output_2",
                "crops/speed_2", "crops/output_2")) {
            grant(helper, owner, cell);
        }
        helper.startSequence().thenExecuteAfter(1, () -> {
            controller.refreshResearch(helper.getLevel());
            helper.assertValueEqual(controller.lockedCards(), 0b11, "both cards locked with the other tabs' cells");
            helper.assertValueEqual(controller.kills(), 1, "batch I counts nothing");
            helper.assertValueEqual(controller.speedPercent(), 100, "speed III counts nothing");
            helper.assertFalse(controller.mayChooseRate(RateMode.BOOST), "Boost refused");
            grant(helper, owner, "animals/speed_2");
        }).thenExecuteAfter(1, () -> {
            controller.refreshResearch(helper.getLevel());
            helper.assertValueEqual(controller.lockedCards(), 0b10, "speed III counts with Speed II");
            grant(helper, owner, "animals/output_2");
        }).thenExecuteAfter(1, () -> {
            controller.refreshResearch(helper.getLevel());
            helper.assertValueEqual(controller.lockedCards(), 0, "batch I counts with Output II");
            helper.assertValueEqual(controller.kills(), 2, "batch I's rolls");
            controller.setRateMode(RateMode.BOOST);
            helper.assertValueEqual(controller.chosenRate(), RateMode.BOOST, "Boost once researched");
        }).thenSucceed();
    }

    /**
     * Scan speed on an animal follows the Animals tab's Sampling cells; the husbandry upgrade itself is the free first
     * cell, and the cell shows it.
     */
    private static void animalScanSpeed(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        try {
            UUID owner = player.getUUID();
            SamplerUpgrades.Kind speed = SamplerUpgrades.Kind.SPEED;
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.ANIMAL), 0,
                    "no scan speed on animals before research");
            grant(helper, owner, "mobs/sampling_2");
            grant(helper, owner, "crops/sampling_2");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.ANIMAL), 0,
                    "the other tabs' cells do not count on animals");
            grant(helper, owner, "animals/sampling_2");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.ANIMAL), 2,
                    "Sampling II on animals");
            grant(helper, owner, "animals/sampling_3");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.ANIMAL), 3,
                    "Sampling III on animals");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, speed, 3, SamplerUpgrades.Subject.MOB), 2,
                    "mobs keep the Mobs cells");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.HUSBANDRY, 1,
                    SamplerUpgrades.Subject.ANIMAL), 1, "the husbandry upgrade is free");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /**
     * The loaded tree has an Animals tab after Crops with every cell in the Speed, Output, Products and Sampling
     * columns in order, both milestones, and the husbandry upgrade in Sampling I.
     */
    private static void tabInGrid(GameTestHelper helper) {
        var index = Research.data(helper.getLevel().getServer(), FarmsResearch.TREE).index();
        List<ResearchGrid.Tab> tabs = ResearchGrid.tabs(index);
        helper.assertTrue(tabs.size() >= 4, "four tabs");
        ResearchGrid.Tab animals = tabs.get(3);
        helper.assertValueEqual(animals.name(), ResearchEntries.ANIMALS, "the fourth tab");
        List<String> columns = List.of("speed", "output", "products", "sampling");
        for (int row = 0; row < ResearchGrid.ROWS; row++) {
            for (int column = 0; column < ResearchGrid.COLUMNS; column++) {
                helper.assertValueEqual(animals.columnName(column), columns.get(column), "column " + column);
                helper.assertTrue(animals.cell(row, column) >= 0, "cell " + row + "/" + column);
                helper.assertValueEqual(index.entries().get(animals.cell(row, column)).id(),
                        MaxtechFarms.id("animals/" + columns.get(column) + "_" + (row + 1)), "cell order");
            }
        }
        helper.assertTrue(animals.milestone(1) >= 0 && animals.milestone(2) >= 0, "rows II and III have milestones");
        var husbandry = index.entries().get(animals.cell(0, 3)).entry();
        helper.assertValueEqual(husbandry.icon().orElseThrow(), MaxtechFarms.id("sampler_husbandry_upgrade_1"),
                "Sampling I shows the husbandry upgrade");
        helper.assertTrue(husbandry.anyOf().isEmpty() && husbandry.requires().isEmpty(), "and costs nothing");
        helper.succeed();
    }

    /** Ten cow cycles (1000 at 0.01) open row II of the Animals tab, not the other tabs'; row III needs more. */
    private static void countersOpenRow(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        StallBlockEntity stall = row(helper, owner, EntityType.COW);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(stall.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    ResearchState team = team(helper, owner);
                    for (int i = 0; i < 9; i++) {
                        passNow(helper);
                    }
                    helper.assertValueEqual(team.counter(TabCounters.ANIMALS.cyclesCounter()), 9L, "9 cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.ANIMALS, 2)),
                            "row II after 9 cycles");
                    passNow(helper);
                    helper.assertTrue(team.completed(FarmsGate.milestone(ResearchEntries.ANIMALS, 2)),
                            "row II after 10 cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.ANIMALS, 3)),
                            "row III needs 100 cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.CROPS, 2)),
                            "the Crops tab's row stays closed");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.MOBS, 2)),
                            "the Mobs tab's row stays closed");
                }).thenSucceed();
    }

    /**
     * With research off a strider runs without its cell, a bucket card gives milk, the rack takes Boost and nothing is
     * earned or counted.
     */
    private static void off(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.ENRICHED, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        StallBlockEntity strider = row(helper, owner, EntityType.STRIDER);
        StallRowControllerBlockEntity controller = StallRowGameTests.controller(helper, CONTROLLER);
        controller.setRateMode(RateMode.BOOST);
        helper.assertTrue(controller.insertToolCard(StallRowGameTests.card(ToolCardItem.Kind.BUCKET)), "card in");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(strider.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(controller.chosenRate(), RateMode.BOOST, "Boost taken");
                    helper.assertValueEqual(controller.lockedToolCards(), 0, "no locked card");
                    passNow(helper);
                    helper.assertTrue(RollGameTests.rolls(helper).succeeded() >= 1, "the strider's cycle");
                    ResearchState team = team(helper, owner);
                    helper.assertValueEqual(team.points(), 0L, "no points");
                    helper.assertValueEqual(team.counter(TabCounters.ANIMALS.cyclesCounter()), 0L, "no cycles");
                    helper.assertTrue(team.seen(TabCounters.ANIMALS.culturedSet()).isEmpty(), "no animals");
                    helper.assertValueEqual(hub.storage().tank().amount() < 4000L, true, "it paid");
                }).thenSucceed();
    }

    private static final BlockPos CONTROLLER = new BlockPos(3, 1, 1);

    /** A row of one stall holding {@code animal} whose controller {@code owner} owns. */
    private static StallBlockEntity row(GameTestHelper helper, UUID owner, EntityType<?> animal) {
        StallRowControllerBlockEntity controller = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(animal, null));
        controller.setOwner(GelVat.ownedBy(owner));
        return StallRowGameTests.stall(helper, new BlockPos(4, 1, 1));
    }

    private static ResearchState team(GameTestHelper helper, UUID owner) {
        return Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, owner);
    }

    private static void grant(GameTestHelper helper, UUID owner, String entry) {
        helper.assertValueEqual(Research.grant(team(helper, owner), MaxtechFarms.id(entry)), Research.Result.DONE,
                "granting " + entry);
    }

    /** Runs one pass of the lab now with every stall due. */
    private static void passNow(GameTestHelper helper) {
        RollGameTests.rolls(helper).setNextRolls(helper.getLevel().getGameTime());
        RollGameTests.rolls(helper).runNow(helper.getLevel().getGameTime());
    }
}
