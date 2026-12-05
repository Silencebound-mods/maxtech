package dev.silencebound.maxtech.farms.neoforge.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/**
 * Danger classes and the success curve in a lab (Farms PRD 5.4, 9): vanilla mobs land in the class their stats give, a
 * tag (the GameTest data pack puts cod in class III) and the config's score cuts override it, a class II specimen rolls
 * on a longer cycle at a higher cost, a failed cycle pays without loot, and the success rolls of a pass repeat for the
 * same pass. Each test that changes config has its own environment batch.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class DangerGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    /** Passes the fixed-seed test repeats. */
    private static final int PASSES = 16;

    private record Case(String name, Consumer<GameTestHelper> test, FarmsConfigEnvironment environment) {
    }

    private static final List<Case> CASES = List.of(
            new Case("danger_vanilla_classes", DangerGameTests::vanillaClasses,
                    new FarmsConfigEnvironment("danger", "", "")),
            new Case("danger_tag_override", DangerGameTests::tagOverride,
                    new FarmsConfigEnvironment("danger_tags", "", "")),
            new Case("danger_config_cuts", DangerGameTests::configCuts,
                    new FarmsConfigEnvironment("danger_cuts", "danger.classIIScore", "5")),
            new Case("rolls_class_ii_slower_and_costlier", DangerGameTests::classIiSlowerAndCostlier,
                    FarmsConfigEnvironment.alwaysSucceeds("class_ii")),
            new Case("rolls_failed_cycle_pays", DangerGameTests::failedCyclePays,
                    new FarmsConfigEnvironment("failed", "success.curve", "1=0")),
            new Case("rolls_fixed_seed", DangerGameTests::fixedSeed,
                    new FarmsConfigEnvironment("fixed_seed", "success.curve;success.maxPercent", "1=50;90")),
            new Case("rolls_medium_basic_band", DangerGameTests::basicBand,
                    FarmsConfigEnvironment.alwaysSucceeds("basic_band")),
            new Case("rolls_medium_enriched_band", DangerGameTests::enrichedBand,
                    FarmsConfigEnvironment.alwaysSucceeds("enriched_band")),
            new Case("rolls_medium_advanced_band", DangerGameTests::advancedBand,
                    FarmsConfigEnvironment.alwaysSucceeds("advanced_band")),
            new Case("rolls_no_medium_runs_nothing", DangerGameTests::noMediumRunsNothing, new FarmsConfigEnvironment(
                    "no_medium", "success.curve;success.maxPercent;rolls.nutrientPerRoll", "1=100;100;0")));

    private DangerGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Case test : CASES) {
            event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                    MaxtechFarms.id(test.name()), test::test);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        int timeout = 2 * FarmsServerConfig.rollsCycleTicks(DangerClass.V) + 200;
        for (Case test : CASES) {
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(test.name()),
                    test.environment());
            event.registerTest(MaxtechFarms.id(test.name()), new FunctionGameTestInstance(
                    ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(test.name())),
                    new TestData<>(environment, STRUCTURE, timeout, 0, true)));
        }
    }

    /**
     * Vanilla mobs by score with the default cuts: cow 10 and zombie 32 (I), enderman 54 (II), ravager 124 and iron
     * golem 130 (III), warden 560 (V); a type without attributes (a boat) scores 0; bosses have no class.
     */
    private static void vanillaClasses(GameTestHelper helper) {
        expect(helper, EntityType.COW, DangerClass.I);
        expect(helper, EntityType.ZOMBIE, DangerClass.I);
        expect(helper, EntityType.ENDERMAN, DangerClass.II);
        expect(helper, EntityType.RAVAGER, DangerClass.III);
        expect(helper, EntityType.IRON_GOLEM, DangerClass.III);
        expect(helper, EntityType.WARDEN, DangerClass.V);
        helper.assertValueEqual(DangerClasses.score(EntityType.ZOMBIE), 32.0, "zombie score");
        helper.assertValueEqual(DangerClasses.score(EntityType.BOAT), 0.0, "score without attributes");
        expect(helper, EntityType.BOAT, DangerClass.I);
        helper.assertValueEqual(DangerClasses.of(EntityType.WITHER), Optional.empty(), "the wither's class");
        helper.assertValueEqual(DangerClasses.of(EntityType.ENDER_DRAGON), Optional.empty(), "the dragon's class");
        helper.succeed();
    }

    /** Cod scores 3 (class I) but the GameTest data pack's {@code danger_class/iii} tag puts it in class III. */
    private static void tagOverride(GameTestHelper helper) {
        helper.assertTrue(DangerClasses.score(EntityType.COD) < FarmsServerConfig.dangerClassIIScore(),
                "cod scores as class I");
        expect(helper, EntityType.COD, DangerClass.III);
        helper.succeed();
    }

    /** With class II from score 5, a cow (10) is class II; the cached score follows the changed cut. */
    private static void configCuts(GameTestHelper helper) {
        expect(helper, EntityType.COW, DangerClass.II);
        expect(helper, EntityType.ENDERMAN, DangerClass.II);
        helper.succeed();
    }

    /**
     * A cow (class I) and an enderman (class II) in one lab: the enderman rolls its longer class II cycle after the cow
     * and pays the class II cost percent of the base nutrient and MU.
     */
    private static void classIiSlowerAndCostlier(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        RollGameTests.vatAt(helper, RollGameTests.VAT_2, "enderman");
        long nutrient = FarmsServerConfig.rollsNutrientPerRoll();
        long mu = FarmsServerConfig.rollsMuPerRoll();
        int percent = FarmsServerConfig.rollsCostPercent(DangerClass.II);
        long[] cowAt = new long[1];
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "the cow rolled"))
                .thenExecute(() -> {
                    cowAt[0] = helper.getLevel().getGameTime();
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "cow loot");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000 - nutrient, "nutrient after the cow");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - mu, "MU after the cow");
                })
                .thenWaitUntil(
                        () -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "the enderman rolled"))
                .thenExecute(() -> {
                    long later = helper.getLevel().getGameTime() - cowAt[0];
                    long expected = (long) FarmsServerConfig.rollsCycleTicks(DangerClass.II)
                            - FarmsServerConfig.rollsCycleTicks(DangerClass.I);
                    helper.assertTrue(Math.abs(later - expected) <= 2,
                            "the enderman rolls " + expected + " ticks after the cow, took " + later);
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000 - nutrient - nutrient * percent / 100,
                            "nutrient after the enderman");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - mu - mu * percent / 100,
                            "MU after the enderman");
                }).thenSucceed();
    }

    /** At a 0 % chance a cycle pays its nutrient and MU and drops nothing. */
    private static void failedCyclePays(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "a cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).succeeded(), 0L, "successes");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.BEEF), 0, "beef");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.LEATHER), 0, "leather");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.rollsNutrientPerRoll(), "nutrient paid");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.rollsMuPerRoll(),
                            "MU paid");
                }).thenSucceed();
    }

    /**
     * At 50 %, the same {@value #PASSES} passes (same lab, same game times) succeed the same way twice, and some of
     * them succeed and some fail.
     */
    private static void fixedSeed(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        RollGameTests.vatAt(helper, RollGameTests.VAT_2, "cow");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    LabRolls rolls = RollGameTests.rolls(helper);
                    long start = helper.getLevel().getGameTime();
                    long[] first = passes(hub, rolls, start);
                    long[] second = passes(hub, rolls, start);
                    helper.assertTrue(Arrays.equals(first, second), "the same passes roll the same: "
                            + Arrays.toString(first) + " vs " + Arrays.toString(second));
                    long total = Arrays.stream(first).sum();
                    helper.assertTrue(total > 0 && total < 2L * PASSES,
                            "some cycles succeed and some fail: " + total + " of " + 2 * PASSES);
                }).thenSucceed();
    }

    /** Runs {@link #PASSES} passes at {@code start}, {@code start + 1}, ...; the successes of each. */
    private static long[] passes(LabHubBlockEntity hub, LabRolls rolls, long start) {
        long[] successes = new long[PASSES];
        for (int pass = 0; pass < PASSES; pass++) {
            hub.storage().tank().set(FluidKey.of(NutrientFluids.BASIC_SOURCE.get()), 1000);
            hub.energy().setStored(5000);
            for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
                hub.storage().slots().set(slot, ItemStack.EMPTY);
            }
            long before = rolls.succeeded();
            rolls.setNextRolls(start + pass);
            rolls.runNow(start + pass);
            successes[pass] = rolls.succeeded() - before;
        }
        return successes;
    }

    /** Basic medium runs classes I-II: a ravager (III) does not roll, an enderman (II) does. */
    private static void basicBand(GameTestHelper helper) {
        band(helper, MediumTier.BASIC, "ravager", "enderman");
    }

    /** Enriched medium runs classes III-IV: a warden (V) does not roll, a ravager (III) does. */
    private static void enrichedBand(GameTestHelper helper) {
        band(helper, MediumTier.ENRICHED, "warden", "ravager");
    }

    /** Advanced medium runs class V: a warden rolls. */
    private static void advancedBand(GameTestHelper helper) {
        band(helper, MediumTier.ADVANCED, null, "warden");
    }

    /**
     * A lab with {@code tier} medium: a vat of {@code refused} rolls and pays nothing for a whole cycle of its class;
     * with {@code allowed} in the same vat instead, it rolls.
     */
    private static void band(GameTestHelper helper, MediumTier tier, @Nullable String refused, String allowed) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        hub.storage().tank().set(FluidKey.of(NutrientFluids.of(tier).source().get()), 1000);
        GelVat vat = RollGameTests.vatAt(helper, RollGameTests.VAT, refused == null ? allowed : refused);
        int wait = refused == null ? 0 : FarmsServerConfig.rollsCycleTicks(DangerClass.V) + 20;
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenIdle(wait).thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L,
                            refused + " rolls with " + tier + " medium");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "medium paid");
                    helper.assertValueEqual(hub.energy().stored(), 5000L, "MU paid");
                    if (refused != null) {
                        // A cage of the allowed mob's size in place of the refused one's.
                        vat.take();
                        for (BlockPos member : BlockPos.betweenClosed(vat.minCorner(),
                                vat.minCorner().offset(vat.sizeX() - 1, vat.sizeY() - 1, vat.sizeZ() - 1))) {
                            helper.getLevel().setBlockAndUpdate(member, Blocks.AIR.defaultBlockState());
                        }
                        RollGameTests.vatAt(helper, RollGameTests.VAT, allowed);
                    }
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L,
                        allowed + " rolled with " + tier + " medium"))
                .thenSucceed();
    }

    /** Without any medium nothing runs, not even a free roll. */
    private static void noMediumRunsNothing(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 0, 5000);
        GelVat vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenIdle(FarmsServerConfig.rollsCycleTicks(DangerClass.I) + 20).thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "rolls without medium");
                    helper.assertValueEqual(hub.energy().stored(), 5000L, "MU without medium");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.BEEF), 0, "beef without medium");
                }).thenSucceed();
    }

    private static void expect(GameTestHelper helper, EntityType<?> type, DangerClass danger) {
        helper.assertValueEqual(DangerClasses.of(type), Optional.of(danger), "class of " + type.getDescriptionId());
    }
}
