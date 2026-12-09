package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralCultures;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatNote;
import dev.silencebound.maxtech.farms.mineral.MineralVatStatus;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchEntries;
import dev.silencebound.maxtech.farms.research.ResearchGrid;
import dev.silencebound.maxtech.farms.research.TabCounters;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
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
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The Minerals tab (FM4 item 10): a mineral vat's successful cycle earns its owner's team points per medium tier, a
 * first-culture bonus once per mineral (a crystal seed is a mineral of its own) and moves the Minerals counters, which
 * open the tab's rows; Nether and End minerals, the mineral vat's cards and rates, void salt's vitrium and the scan
 * speed on beds wait for the tab's cells, not the Mobs tab's; with research off everything grows and nothing is earned.
 * Every cycle succeeds, and every test owns its vats with fresh player ids.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class MineralResearchGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos VAT = RollGameTests.VAT;
    private static final BlockPos VAT_2 = RollGameTests.VAT_2;
    /** The test pack's culture: one phosphorite, and one raw vitrium behind {@code mineral_vitrium}, every roll. */
    private static final ResourceLocation GATED = MaxtechFarms.id("test_gated");
    private static final String ALWAYS = "success.curve;success.maxPercent;minerals.crystalSuccessPercent;research.mode";
    private static final Map<String, Consumer<GameTestHelper>> TREE = Map.ofEntries(
            Map.entry("mineral_research_points_per_pass", MineralResearchGameTests::perPass),
            Map.entry("mineral_research_bonus_once_per_mineral", MineralResearchGameTests::bonusOnce),
            Map.entry("mineral_research_nether_waits_for_containment",
                    helper -> mediumGate(helper, MineralBed.CINDERITE, MediumTier.ENRICHED, "minerals/containment_2")),
            Map.entry("mineral_research_end_waits_for_containment",
                    helper -> mediumGate(helper, MineralBed.VOID_SALT, MediumTier.ADVANCED, "minerals/containment_3")),
            Map.entry("mineral_research_cards_and_rates", MineralResearchGameTests::cardsAndRates),
            Map.entry("mineral_research_vitrium_output", MineralResearchGameTests::vitrium),
            Map.entry("mineral_research_bed_scan_speed", MineralResearchGameTests::bedScanSpeed),
            Map.entry("mineral_research_tab_in_grid", MineralResearchGameTests::tabInGrid));
    /** Milestone targets at 0.01: row II at 4 cycles and 1 mineral, row III at 40 cycles and 1 mineral. */
    private static final Map<String, Consumer<GameTestHelper>> TREE_CHEAP = Map.of("mineral_research_counters_open_row",
            MineralResearchGameTests::countersOpenRow);
    private static final Map<String, Consumer<GameTestHelper>> OFF = Map.of("mineral_research_off_open",
            MineralResearchGameTests::off);
    private static final List<Map<String, Consumer<GameTestHelper>>> ALL = List.of(TREE, TREE_CHEAP, OFF);

    private MineralResearchGameTests() {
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
        register(event, TREE, new FarmsConfigEnvironment("mineral_research_tree", ALWAYS, "1=100;100;100;tree"));
        register(event, TREE_CHEAP, new FarmsConfigEnvironment("mineral_research_tree_cheap",
                ALWAYS + ";research.costMultiplier", "1=100;100;100;tree;0.01"));
        register(event, OFF, new FarmsConfigEnvironment("mineral_research_off", ALWAYS, "1=100;100;100;off"));
    }

    private static void register(RegisterGameTestsEvent event, Map<String, Consumer<GameTestHelper>> tests,
            FarmsConfigEnvironment config) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(config.batch()),
                config);
        for (String name : tests.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 3 * MineralVatGameTests.cycle() + 200, 0, true)));
        }
    }

    /**
     * A cinderite vat (enriched) earns its owner's team twice the points per cycle each pass and the bonus with the
     * first; the Minerals tab counts each cycle and cinderite once, the Mobs tab nothing.
     */
    private static void perPass(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.ENRICHED, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        grant(helper, owner, "minerals/containment_2");
        MineralVatBlockEntity vat = owned(helper, VAT, MineralBed.CINDERITE, owner);
        long perTier = FarmsServerConfig.researchMineralsPointsPerCycle();
        long bonus = FarmsServerConfig.researchMineralsFirstCultureBonus();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    ResearchState team = team(helper, owner);
                    passNow(helper);
                    helper.assertValueEqual(team.points(), 2 * perTier + bonus, "points of the first pass");
                    passNow(helper);
                    long succeeded = RollGameTests.rolls(helper).succeeded();
                    helper.assertValueEqual(team.points(), succeeded * 2 * perTier + bonus,
                            "points of every pass, the bonus once");
                    helper.assertValueEqual(team.counter(TabCounters.MINERALS.cyclesCounter()), succeeded,
                            "cycles counted");
                    helper.assertValueEqual(team.seen(TabCounters.MINERALS.culturedSet()),
                            Set.of(BedContent.specimen(MineralBed.CINDERITE).id()), "minerals cultured");
                    helper.assertValueEqual(team.counter(TabCounters.MOBS.cyclesCounter()), 0L, "no Mobs cycles");
                }).thenSucceed();
    }

    /**
     * A phosphorite vat and a crystal seed of one owner earn two bonuses in their first pass and none after: the seed
     * is a mineral of its own, at tier 1 in any tank.
     */
    private static void bonusOnce(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.ADVANCED, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        MineralVatBlockEntity phosphorite = owned(helper, VAT, MineralBed.PHOSPHORITE, owner);
        MineralVatBlockEntity seed = owned(helper, VAT_2, MineralBed.PHOSPHORITE, owner);
        seed.setSpecimen(new ItemStack(BedContent.CRYSTAL_SEED.get()));
        long perTier = FarmsServerConfig.researchMineralsPointsPerCycle();
        long bonus = FarmsServerConfig.researchMineralsFirstCultureBonus();
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(phosphorite.nextRoll() >= 0, "the phosphorite's cycle started");
            helper.assertTrue(seed.nextRoll() >= 0, "the seed's cycle started");
        }).thenExecute(() -> {
            ResearchState team = team(helper, owner);
            passNow(helper);
            helper.assertValueEqual(team.points(), 2 * perTier + 2 * bonus, "a bonus for each mineral");
            helper.assertValueEqual(team.seen(TabCounters.MINERALS.culturedSet()),
                    Set.of(BedContent.specimen(MineralBed.PHOSPHORITE).id(), MineralCultures.CRYSTAL_SEED),
                    "phosphorite and the crystal seed");
            passNow(helper);
            helper.assertValueEqual(team.points(), 4 * perTier + 2 * bonus, "no bonus the second time");
        }).thenSucceed();
    }

    /**
     * A Nether or End mineral in a tank of its tier waits for its Containment cell: no cycle is paid, the status says
     * so; the Mobs tab's cell does not open it; the Minerals cell wakes it and it rolls.
     */
    private static void mediumGate(GameTestHelper helper, MineralBed bed, MediumTier tier, String cell) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, tier, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        MineralVatBlockEntity vat = owned(helper, VAT, bed, owner);
        grant(helper, owner, cell.replace("minerals/", "mobs/"));
        helper.startSequence().thenIdle(MineralVatGameTests.cycle() + 20).thenExecute(() -> {
            helper.assertTrue(vat.isMineralLocked(), "locked without the Minerals cell");
            helper.assertValueEqual(MineralVatStatus.of(vat), MineralVatStatus.NEEDS_RESEARCH, "the status");
            helper.assertValueEqual(MineralVatNote.of(vat),
                    tier == MediumTier.ADVANCED ? MineralVatNote.CELL_ADVANCED : MineralVatNote.CELL_ENRICHED,
                    "the note names the cell");
            helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "no cycle");
            helper.assertValueEqual(hub.storage().tank().amount(), 4000L, "nothing paid");
            grant(helper, owner, cell);
        }).thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() >= 1, "rolls once researched"))
                .thenExecute(() -> helper.assertFalse(vat.isMineralLocked(), "open")).thenSucceed();
    }

    /**
     * On a mineral vat, speed III and batch I count only with the Minerals tab's cells and the Boost rate is refused
     * until Output II; the Mobs tab's cells open them for gel vats only.
     */
    private static void cardsAndRates(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        MineralVatBlockEntity vat = owned(helper, VAT, MineralBed.PHOSPHORITE, owner);
        vat.slots().set(MineralVatBlockEntity.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 3));
        vat.slots().set(MineralVatBlockEntity.UPGRADE_FIRST + 1,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        grant(helper, owner, "mobs/speed_2");
        grant(helper, owner, "mobs/output_2");
        vat.refreshResearch(helper.getLevel());
        helper.assertValueEqual(vat.lockedCards(), 0b11, "both cards locked with only the Mobs cells");
        helper.assertValueEqual(vat.kills(), 1, "batch I counts nothing");
        helper.assertValueEqual(vat.speedPercent(), 100, "speed III counts nothing");
        vat.setRateMode(RateMode.BOOST);
        helper.assertValueEqual(vat.chosenRate(), RateMode.NORMAL, "Boost refused");
        grant(helper, owner, "minerals/speed_2");
        vat.refreshResearch(helper.getLevel());
        helper.assertValueEqual(vat.lockedCards(), 0b10, "speed III counts with Speed II");
        grant(helper, owner, "minerals/output_2");
        vat.refreshResearch(helper.getLevel());
        helper.assertValueEqual(vat.lockedCards(), 0, "batch I counts with Output II");
        helper.assertValueEqual(vat.kills(), 2, "batch I's rolls");
        vat.setRateMode(RateMode.BOOST);
        helper.assertValueEqual(vat.chosenRate(), RateMode.BOOST, "Boost once researched");
        helper.assertFalse(vat.isRateLocked(), "Boost runs");
        helper.succeed();
    }

    /** An output that names {@code mineral_vitrium} is not rolled until Output III, the other outputs are. */
    private static void vitrium(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        MineralVatBlockEntity vat = owned(helper, VAT, MineralBed.PHOSPHORITE, owner);
        vat.setSpecimen(SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, GATED)));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    passNow(helper);
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()), 1,
                            "phosphorite rolls");
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.RAW_VITRIUM.get()), 0,
                            "no vitrium without Output III");
                    grant(helper, owner, "minerals/output_3");
                    passNow(helper);
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.RAW_VITRIUM.get()), 1,
                            "vitrium with Output III");
                }).thenSucceed();
    }

    /** Scan speed on a bed follows the Minerals tab's Sampling cells, on a mob the Mobs tab's. */
    private static void bedScanSpeed(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        try {
            UUID owner = player.getUUID();
            helper.assertValueEqual(
                    SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.SPEED, 3, SamplerUpgrades.Subject.BED),
                    0, "no scan speed on beds before research");
            grant(helper, owner, "mobs/sampling_2");
            helper.assertValueEqual(
                    SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.SPEED, 3, SamplerUpgrades.Subject.MOB),
                    2, "the Mobs cell on mobs");
            helper.assertValueEqual(
                    SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.SPEED, 3, SamplerUpgrades.Subject.BED),
                    0, "the Mobs cell does not count on beds");
            grant(helper, owner, "minerals/sampling_2");
            helper.assertValueEqual(
                    SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.SPEED, 3, SamplerUpgrades.Subject.BED),
                    2, "Sampling II on beds");
            grant(helper, owner, "minerals/sampling_3");
            helper.assertValueEqual(
                    SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.SPEED, 3, SamplerUpgrades.Subject.BED),
                    3, "Sampling III on beds");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.MINERAL, 1,
                    SamplerUpgrades.Subject.BED), 1, "the mineral upgrade is free");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** The loaded tree has a Minerals tab after Mobs, with every cell and both milestones in place. */
    private static void tabInGrid(GameTestHelper helper) {
        var index = Research.data(helper.getLevel().getServer(), FarmsResearch.TREE).index();
        List<ResearchGrid.Tab> tabs = ResearchGrid.tabs(index);
        helper.assertTrue(tabs.size() >= 2, "two tabs");
        ResearchGrid.Tab minerals = tabs.get(1);
        helper.assertValueEqual(minerals.name(), ResearchEntries.MINERALS, "the second tab");
        for (int row = 0; row < ResearchGrid.ROWS; row++) {
            for (int column = 0; column < ResearchGrid.COLUMNS; column++) {
                helper.assertTrue(minerals.cell(row, column) >= 0, "cell " + row + "/" + column);
            }
        }
        helper.assertTrue(minerals.milestone(1) >= 0 && minerals.milestone(2) >= 0, "rows II and III have milestones");
        helper.succeed();
    }

    /**
     * Four phosphorite cycles (400 at 0.01) open row II of the Minerals tab, not the Mobs tab's; row III needs more.
     */
    private static void countersOpenRow(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        MineralVatBlockEntity vat = owned(helper, VAT, MineralBed.PHOSPHORITE, owner);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    ResearchState team = team(helper, owner);
                    for (int i = 0; i < 3; i++) {
                        passNow(helper);
                    }
                    helper.assertValueEqual(team.counter(TabCounters.MINERALS.cyclesCounter()), 3L, "three cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.MINERALS, 2)),
                            "row II after three cycles");
                    passNow(helper);
                    helper.assertTrue(team.completed(FarmsGate.milestone(ResearchEntries.MINERALS, 2)),
                            "row II after four cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.MINERALS, 3)),
                            "row III needs 40 cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone(ResearchEntries.MOBS, 2)),
                            "the Mobs tab's row stays closed");
                }).thenSucceed();
    }

    /** With research off an End mineral grows without its cell, with Boost, and earns and counts nothing. */
    private static void off(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.ADVANCED, 4000, 50_000);
        UUID owner = UUID.randomUUID();
        MineralVatBlockEntity vat = owned(helper, VAT, MineralBed.VOID_SALT, owner);
        vat.setRateMode(RateMode.BOOST);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertFalse(vat.isMineralLocked(), "open with research off");
                    helper.assertValueEqual(vat.chosenRate(), RateMode.BOOST, "Boost taken");
                    passNow(helper);
                    helper.assertTrue(RollGameTests.rolls(helper).succeeded() >= 1, "the void salt's cycle");
                    ResearchState team = team(helper, owner);
                    helper.assertValueEqual(team.points(), 0L, "no points");
                    helper.assertValueEqual(team.counter(TabCounters.MINERALS.cyclesCounter()), 0L, "no cycles");
                    helper.assertTrue(team.seen(TabCounters.MINERALS.culturedSet()).isEmpty(), "no minerals");
                }).thenSucceed();
    }

    private static MineralVatBlockEntity owned(GameTestHelper helper, BlockPos pos, MineralBed bed, UUID owner) {
        MineralVatBlockEntity vat = MineralVatGameTests.mineralVat(helper, pos, bed);
        vat.setOwner(GelVat.ownedBy(owner));
        return vat;
    }

    private static ResearchState team(GameTestHelper helper, UUID owner) {
        return Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, owner);
    }

    private static void grant(GameTestHelper helper, UUID owner, String entry) {
        helper.assertValueEqual(Research.grant(team(helper, owner), MaxtechFarms.id(entry)), Research.Result.DONE,
                "granting " + entry);
    }

    /** Runs one pass of the lab now with every vat due. */
    private static void passNow(GameTestHelper helper) {
        RollGameTests.rolls(helper).setNextRolls(helper.getLevel().getGameTime());
        RollGameTests.rolls(helper).runNow(helper.getLevel().getGameTime());
    }
}
