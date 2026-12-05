package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.TabCounters;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchData;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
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
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Research points and milestone counters from running vats (Farms PRD 6, 13.2): a successful cycle gives the vat
 * owner's team points times the danger class, once per pass whatever the batch; the first culture of a mob gives a
 * bonus once per team; the Mobs tab counts cycles and cultured mobs, which complete a row's milestone in tree and
 * milestones mode; ownerless vats and research off earn nothing; the counts survive a save. Every cycle succeeds, and
 * every test owns its vats with fresh player ids.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class ResearchPointsGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final String ALWAYS = "success.curve;success.maxPercent;research.mode";
    private static final Map<String, Consumer<GameTestHelper>> TREE = Map.ofEntries(
            Map.entry("research_points_per_pass_to_owner_team", ResearchPointsGameTests::perPass),
            Map.entry("research_points_batch_counts_once", ResearchPointsGameTests::batchOnce),
            Map.entry("research_points_ownerless_earn_nothing", ResearchPointsGameTests::ownerless),
            Map.entry("research_points_bonus_once_per_mob_and_team", ResearchPointsGameTests::bonusOnce),
            Map.entry("research_points_counters_survive_save", ResearchPointsGameTests::saved));
    /** Milestone targets at 0.01: row II at 2 cycles and 1 mob, row III at 20 cycles and 1 mob. */
    private static final Map<String, Consumer<GameTestHelper>> TREE_CHEAP = Map.of(
            "research_points_milestone_opens_row_tree", ResearchPointsGameTests::milestoneTree,
            "research_points_granted_row_opens_reached_next", ResearchPointsGameTests::grantedThenNext);
    private static final Map<String, Consumer<GameTestHelper>> MILESTONES_CHEAP = Map
            .of("research_points_milestone_opens_row_milestones", ResearchPointsGameTests::milestoneRows);
    private static final Map<String, Consumer<GameTestHelper>> OFF = Map.of("research_points_off_earns_nothing",
            ResearchPointsGameTests::off);
    private static final List<Map<String, Consumer<GameTestHelper>>> ALL = List.of(TREE, TREE_CHEAP, MILESTONES_CHEAP,
            OFF);

    private ResearchPointsGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map<String, Consumer<GameTestHelper>> tests : ALL) {
            for (Map.Entry<String, Consumer<GameTestHelper>> test : tests.entrySet()) {
                event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                        MaxtechFarms.id(test.getKey()), test::getValue);
            }
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        // Class III starts at its own chance; at 100 the golem succeeds every cycle too.
        register(event, TREE,
                new FarmsConfigEnvironment("research_points_tree", ALWAYS + ";success.startIII", "1=100;100;tree;100"));
        register(event, TREE_CHEAP, new FarmsConfigEnvironment("research_points_tree_cheap",
                ALWAYS + ";research.costMultiplier", "1=100;100;tree;0.01"));
        register(event, MILESTONES_CHEAP, new FarmsConfigEnvironment("research_points_milestones_cheap",
                ALWAYS + ";research.costMultiplier", "1=100;100;milestones;0.01"));
        register(event, OFF, new FarmsConfigEnvironment("research_points_off", ALWAYS, "1=100;100;off"));
    }

    private static void register(RegisterGameTestsEvent event, Map<String, Consumer<GameTestHelper>> tests,
            FarmsConfigEnvironment config) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(config.batch()),
                config);
        for (String name : tests.keySet()) {
            event.registerTest(MaxtechFarms.id(name), new FunctionGameTestInstance(
                    ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)),
                    new TestData<>(environment, STRUCTURE, 3 * RollGameTests.cycle() + 200, 0, true)));
        }
    }

    /**
     * A class III iron golem earns its owner's team three times the points per cycle each pass, and the bonus with the
     * first; the Mobs tab counts each cycle and the golem once.
     */
    private static void perPass(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 0, 100_000);
        hub.storage().tank().set(FluidKey.of(NutrientFluids.ENRICHED_SOURCE.get()), 8000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "iron_golem", owner);
        grant(helper, owner, "mobs/containment_2");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.dangerClass(), DangerClass.III, "class of the golem");
                    long perCycle = 3 * FarmsServerConfig.researchPointsPerCycle();
                    passNow(helper);
                    ResearchState team = team(helper, owner);
                    helper.assertValueEqual(team.points(), perCycle + FarmsServerConfig.researchFirstCultureBonus(),
                            "points of the first pass");
                    passNow(helper);
                    long succeeded = RollGameTests.rolls(helper).succeeded();
                    helper.assertValueEqual(team.points(),
                            succeeded * perCycle + FarmsServerConfig.researchFirstCultureBonus(),
                            "points of every pass, the bonus once");
                    helper.assertValueEqual(team.counter(TabCounters.MOBS.cyclesCounter()), succeeded,
                            "cycles counted");
                    helper.assertValueEqual(team.seen(TabCounters.MOBS.culturedSet()),
                            Set.of(ResourceLocation.withDefaultNamespace("iron_golem")), "mobs cultured");
                    helper.assertValueEqual(team.tokens(), 0, "points pay no skip tokens");
                }).thenSucceed();
    }

    /** A cow with batch II (four kills) earns the points of one cycle, not of four kills. */
    private static void batchOnce(GameTestHelper helper) {
        RollGameTests.lab(helper, 4000, 10_000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        grant(helper, owner, "mobs/output_2");
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 2));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.kills(), 4, "the batch card counts");
                    helper.assertValueEqual(vat.dangerClass(), DangerClass.I, "class of the cow");
                    passNow(helper);
                    long succeeded = RollGameTests.rolls(helper).succeeded();
                    ResearchState team = team(helper, owner);
                    helper.assertValueEqual(team.points(), succeeded * FarmsServerConfig.researchPointsPerCycle()
                            + FarmsServerConfig.researchFirstCultureBonus(), "one cycle's points per pass");
                    helper.assertValueEqual(team.counter(TabCounters.MOBS.cyclesCounter()), succeeded,
                            "one cycle counted per pass");
                }).thenSucceed();
    }

    /** A vat whose owner was taken away runs but earns nothing, neither its former owner nor the empty owner id. */
    private static void ownerless(GameTestHelper helper) {
        RollGameTests.lab(helper, 2000, 5000);
        UUID former = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", former);
        vat.setOwner(OwnerRecord.UNOWNED);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    passNow(helper);
                    helper.assertTrue(RollGameTests.rolls(helper).succeeded() >= 1, "the cow's cycle succeeded");
                    ResearchState team = team(helper, former);
                    helper.assertValueEqual(team.points(), 0L, "no points");
                    helper.assertValueEqual(team.counter(TabCounters.MOBS.cyclesCounter()), 0L, "no cycles");
                    helper.assertTrue(team.seen(TabCounters.MOBS.culturedSet()).isEmpty(), "no mobs");
                    helper.assertValueEqual(team(helper, OwnerRecord.UNOWNED.owner()).points(), 0L,
                            "no points for the empty owner id");
                }).thenSucceed();
    }

    /**
     * A cow and a chicken of one owner earn two bonuses in their first pass and none after; the chicken is the team's
     * second mob. Another team's cow earns that team its own bonus.
     */
    private static void bonusOnce(GameTestHelper helper) {
        RollGameTests.lab(helper, 4000, 10_000);
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        GelVat cow = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        GelVat chicken = ownedVat(helper, RollGameTests.VAT_2, "chicken", owner);
        long bonus = FarmsServerConfig.researchFirstCultureBonus();
        long perCycle = FarmsServerConfig.researchPointsPerCycle();
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(cow.nextRoll() >= 0, "the cow's cycle started");
            helper.assertTrue(chicken.nextRoll() >= 0, "the chicken's cycle started");
        }).thenExecute(() -> {
            helper.assertValueEqual(cow.dangerClass(), DangerClass.I, "class of the cow");
            helper.assertValueEqual(chicken.dangerClass(), DangerClass.I, "class of the chicken");
            passNow(helper);
            ResearchState team = team(helper, owner);
            helper.assertValueEqual(team.points(), 2 * perCycle + 2 * bonus, "a bonus for each mob");
            helper.assertValueEqual(team.seen(TabCounters.MOBS.culturedSet()).size(), 2, "two mobs cultured");
            passNow(helper);
            helper.assertValueEqual(team.points(), 4 * perCycle + 2 * bonus, "no bonus the second time");
            chicken.setOwner(GelVat.ownedBy(other));
            passNow(helper);
            helper.assertValueEqual(team.points(), 5 * perCycle + 2 * bonus, "the cow alone");
            helper.assertValueEqual(team(helper, other).points(), perCycle + bonus, "the other team's own bonus");
        }).thenSucceed();
    }

    /** The team's points, cycles and cultured mobs survive a save and load of the tree's progress. */
    private static void saved(GameTestHelper helper) {
        RollGameTests.lab(helper, 2000, 5000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    passNow(helper);
                    passNow(helper);
                    ResearchState team = team(helper, owner);
                    ResearchData data = Research.data(helper.getLevel().getServer(), FarmsResearch.TREE);
                    var type = FarmsResearch.TREE.savedDataType();
                    Tag tag = type.codec().encodeStart(NbtOps.INSTANCE, data).getOrThrow();
                    ResearchState back = type.codec().parse(NbtOps.INSTANCE, tag).getOrThrow().existing(team.team())
                            .orElseThrow();
                    helper.assertTrue(team.counter(TabCounters.MOBS.cyclesCounter()) >= 2, "cycles counted");
                    helper.assertValueEqual(back.counter(TabCounters.MOBS.cyclesCounter()),
                            team.counter(TabCounters.MOBS.cyclesCounter()), "cycles after the load");
                    helper.assertValueEqual(back.seen(TabCounters.MOBS.culturedSet()),
                            team.seen(TabCounters.MOBS.culturedSet()), "mobs after the load");
                    helper.assertValueEqual(back.points(), team.points(), "points after the load");
                }).thenSucceed();
    }

    /** In tree mode the second cycle completes row II's milestone; row III's needs more cycles. */
    private static void milestoneTree(GameTestHelper helper) {
        RollGameTests.lab(helper, 2000, 5000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    ResearchState team = team(helper, owner);
                    passNow(helper);
                    helper.assertValueEqual(team.counter(TabCounters.MOBS.cyclesCounter()), 1L, "one cycle");
                    helper.assertFalse(team.completed(FarmsGate.milestone("mobs", 2)), "row II after one cycle");
                    passNow(helper);
                    helper.assertTrue(team.completed(FarmsGate.milestone("mobs", 2)), "row II after two cycles");
                    helper.assertFalse(team.completed(FarmsGate.milestone("mobs", 3)), "row III needs 20 cycles");
                    helper.assertFalse(team.completed(MaxtechFarms.id("mobs/speed_2")), "cells stay to be bought");
                }).thenSucceed();
    }

    /** Cycles already past row III's target complete it as soon as row II is granted. */
    private static void grantedThenNext(GameTestHelper helper) {
        UUID owner = UUID.randomUUID();
        ResearchState team = team(helper, owner);
        Research.count(team, TabCounters.MOBS.cyclesCounter(), 25);
        helper.assertFalse(team.completed(FarmsGate.milestone("mobs", 2)), "no mob cultured yet");
        TabCounters.MOBS.cultured(team, ResourceLocation.withDefaultNamespace("cow"));
        helper.assertTrue(team.completed(FarmsGate.milestone("mobs", 2)), "row II once a mob is cultured");
        helper.assertTrue(team.completed(FarmsGate.milestone("mobs", 3)), "row III right after it");
        UUID second = UUID.randomUUID();
        ResearchState granted = team(helper, second);
        Research.count(granted, TabCounters.MOBS.cyclesCounter(), 25);
        Research.see(granted, TabCounters.MOBS.culturedSet(), ResourceLocation.withDefaultNamespace("cow"));
        helper.assertFalse(granted.completed(FarmsGate.milestone("mobs", 3)), "row III waits for row II");
        grant(helper, second, "mobs/milestone_2");
        helper.assertTrue(granted.completed(FarmsGate.milestone("mobs", 3)), "row III once row II is granted");
        helper.succeed();
    }

    /** With milestones only, the cycles that complete row II open its cells: the batch I card counts. */
    private static void milestoneRows(GameTestHelper helper) {
        RollGameTests.lab(helper, 4000, 10_000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.kills(), 1, "the batch card is locked");
                    passNow(helper);
                    passNow(helper);
                    helper.assertTrue(team(helper, owner).completed(FarmsGate.milestone("mobs", 2)),
                            "row II's milestone");
                }).thenWaitUntil(() -> helper.assertValueEqual(vat.kills(), 2, "the batch card counts")).thenSucceed();
    }

    /** With research off a vat's cycles earn nothing and count nothing. */
    private static void off(GameTestHelper helper) {
        RollGameTests.lab(helper, 2000, 5000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    passNow(helper);
                    helper.assertTrue(RollGameTests.rolls(helper).succeeded() >= 1, "the cow's cycle succeeded");
                    ResearchState team = team(helper, owner);
                    helper.assertValueEqual(team.points(), 0L, "no points");
                    helper.assertValueEqual(team.counter(TabCounters.MOBS.cyclesCounter()), 0L, "no cycles");
                    helper.assertTrue(team.seen(TabCounters.MOBS.culturedSet()).isEmpty(), "no mobs");
                }).thenSucceed();
    }

    private static GelVat ownedVat(GameTestHelper helper, BlockPos pos, String mob, UUID owner) {
        GelVat vat = RollGameTests.vatAt(helper, pos, mob);
        ItemStack specimen = vat.take();
        vat.setOwner(GelVat.ownedBy(owner));
        vat.setSpecimen(specimen);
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
