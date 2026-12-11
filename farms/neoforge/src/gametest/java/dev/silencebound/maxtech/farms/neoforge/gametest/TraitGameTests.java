package dev.silencebound.maxtech.farms.neoforge.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralCultures;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.mineral.MineralVatStatus;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.rack.PlotStatus;
import dev.silencebound.maxtech.farms.rack.RackPlot;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallStatus;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatStatus;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Values and traits in every specimen block kind (Farms PRD 7.1, FM7 item 1): Gain's bonus rolls, Frugal's free cycle
 * and its count over a save, Hardy's dry run and a plain specimen's pause. Each test drives the lab's pass by hand
 * ({@link LabRolls#runNow}) at chosen game times; the configured cycles are long enough that the scheduler rolls
 * nothing in between.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class TraitGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    /** A mineral vat beside the tube, on the side no other block uses. */
    private static final BlockPos MINERAL = new BlockPos(2, 1, 0);
    private static final BlockPos PLOT = new BlockPos(4, 1, 1);
    private static final long MU = 50_000;
    private static final int GAIN_PASSES = 50;
    private static final int LUCKY_PASSES = 40;
    private static final String CERTAIN = "success.curve;success.maxPercent";
    private static final String CERTAIN_VALUES = "1=100;100";

    /** The specimen block kinds. */
    private enum Kind {
        GEL_VAT, MINERAL_VAT, SOIL_PLOT, STALL;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }

    private static final Map<String, Test> TESTS = tests();

    private TraitGameTests() {
    }

    private static Map<String, Test> tests() {
        Map<String, Test> tests = new HashMap<>();
        for (Kind kind : Kind.values()) {
            // Gain 10 always rolls once more, so the yields differ well beyond the loot's noise.
            tests.put("trait_gain_" + kind.id(), new Test(helper -> gain(helper, kind),
                    CERTAIN + ";traits.gainPercentAt10", CERTAIN_VALUES + ";100"));
            tests.put("trait_frugal_" + kind.id(),
                    new Test(helper -> frugal(helper, kind), CERTAIN + ";traits.frugalEvery", CERTAIN_VALUES + ";4"));
            tests.put("trait_hardy_" + kind.id(), new Test(helper -> hardy(helper, kind),
                    CERTAIN + ";traits.hardySpeedPercent", CERTAIN_VALUES + ";50"));
            tests.put("trait_frugal_hardy_" + kind.id(), new Test(helper -> frugalHardy(helper, kind),
                    CERTAIN + ";traits.frugalEvery", CERTAIN_VALUES + ";4"));
            tests.put("trait_swap_resets_" + kind.id(), new Test(helper -> swapResets(helper, kind),
                    CERTAIN + ";traits.frugalEvery", CERTAIN_VALUES + ";4"));
        }
        tests.put("trait_lucky_mineral_vat",
                new Test(TraitGameTests::luckyMineral, CERTAIN + ";traits.luckyMultiplier", CERTAIN_VALUES + ";10.0"));
        return Map.copyOf(tests);
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue().function();
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            String name = test.getKey();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, test.getValue().options(), test.getValue().values()));
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 400, 0, true)));
        }
    }

    /**
     * The same passes at Gain 1 and then at Gain 10, which rolls every success's table twice here
     * ({@code traits.gainPercentAt10} 100): Gain 10 yields at least half as much again over the run, every pass rolled
     * in both halves. Loot rolls on the level's random, so the margin covers the noise of 50 passes.
     */
    private static void gain(GameTestHelper helper, Kind kind) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 16_000, MU);
        place(helper, kind, specimen(kind, 1, Set.of()));
        long start = helper.getLevel().getGameTime() + 10;
        helper.startSequence().thenWaitUntil(() -> ready(helper, kind)).thenExecute(() -> {
            LabRolls rolls = RollGameTests.rolls(helper);
            int one = 0;
            for (int i = 0; i < GAIN_PASSES; i++) {
                pass(rolls, start + i);
                one += takeOutput(hub);
            }
            helper.assertValueEqual(rolls.succeeded(), (long) GAIN_PASSES, "successes at Gain 1");
            setSpecimen(block(helper, kind), specimen(kind, 10, Set.of()));
            int ten = 0;
            for (int i = 0; i < GAIN_PASSES; i++) {
                pass(rolls, start + i);
                ten += takeOutput(hub);
            }
            helper.assertValueEqual(rolls.succeeded(), 2L * GAIN_PASSES, "successes at Gain 10");
            helper.assertTrue(one > 0, "Gain 1 yields");
            helper.assertTrue(2 * ten >= 3 * one, "Gain 10 yields more than Gain 1: " + ten + " against " + one);
        }).thenSucceed();
    }

    /** Empties the hub's output; the items it held. */
    private static int takeOutput(LabHubBlockEntity hub) {
        int total = MineralVatGameTests.outputTotal(hub);
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, ItemStack.EMPTY);
        }
        return total;
    }

    /**
     * A Frugal specimen pays nutrient for three cycles and none for the fourth; the count goes on over a save and load
     * after the second cycle, and the fifth cycle pays again.
     */
    private static void frugal(GameTestHelper helper, Kind kind) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 10_000, MU);
        place(helper, kind, specimen(kind, 1, Set.of(SpecimenTrait.FRUGAL)));
        long start = helper.getLevel().getGameTime() + 10;
        long[] cost = new long[1];
        LabSpecimen[] loaded = new LabSpecimen[1];
        helper.startSequence().thenWaitUntil(() -> ready(helper, kind)).thenExecute(() -> {
            LabRolls rolls = RollGameTests.rolls(helper);
            cost[0] = paidNutrient(hub, rolls, start);
            helper.assertTrue(cost[0] > 0, "the first cycle pays nutrient");
            helper.assertValueEqual(paidNutrient(hub, rolls, start + 1), cost[0], "the second cycle's nutrient");
            LabSpecimen before = block(helper, kind);
            helper.assertValueEqual(before.traitRuns().frugalCount(), 2, "Frugal's count");
            loaded[0] = reload(helper, kind, before);
            helper.assertValueEqual(loaded[0].traitRuns().frugalCount(), 2, "Frugal's count after the load");
        }).thenWaitUntil(() -> helper.assertTrue(inLab(loaded[0]), "the loaded block is in the lab"))
                .thenExecute(() -> {
                    LabRolls rolls = RollGameTests.rolls(helper);
                    helper.assertValueEqual(paidNutrient(hub, rolls, start + 2), cost[0], "the third cycle's nutrient");
                    helper.assertValueEqual(paidNutrient(hub, rolls, start + 3), 0L, "the fourth cycle is free");
                    helper.assertValueEqual(paidNutrient(hub, rolls, start + 4), cost[0], "the fifth cycle's nutrient");
                    helper.assertValueEqual(rolls.rolled(), 5L, "cycles paid");
                }).thenSucceed();
    }

    /**
     * A Hardy specimen that never ran waits on an empty tank (status No medium); once it ran on medium the block
     * remembers the tier, over a save and load too. With the tank emptied it runs dry: status Running dry, MU only, no
     * nutrient, a success, its next cycle at {@code traits.hardySpeedPercent} (50 here) of the speed. A tank with some
     * nutrient but less than the cost counts as dry too. A plain specimen in the block pauses on an empty tank and
     * shows No medium, even when the block remembers a tier.
     */
    private static void hardy(GameTestHelper helper, Kind kind) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 0, MU);
        place(helper, kind, specimen(kind, 1, Set.of(SpecimenTrait.HARDY)));
        long start = helper.getLevel().getGameTime() + 10;
        LabSpecimen[] current = new LabSpecimen[1];
        long[] normal = new long[1];
        long[] cost = new long[1];
        helper.startSequence().thenWaitUntil(() -> ready(helper, kind)).thenExecute(() -> {
            LabRolls rolls = RollGameTests.rolls(helper);
            pass(rolls, start);
            helper.assertValueEqual(rolls.rolled(), 0L, "a Hardy block that never ran waits on an empty tank");
            helper.assertValueEqual(hub.energy().stored(), MU, "MU before the block ran");
            helper.assertValueEqual(status(block(helper, kind)), "NO_MEDIUM", "status of a Hardy block that never ran");
            hub.storage().tank().set(FluidKey.of(NutrientFluids.of(MediumTier.BASIC).source().get()), 1000);
            pass(rolls, start + 1);
            helper.assertValueEqual(rolls.rolled(), 1L, "the cycle on medium");
            LabSpecimen block = block(helper, kind);
            normal[0] = block.nextRoll() - (start + 1);
            cost[0] = 1000 - hub.storage().tank().amount();
            helper.assertTrue(cost[0] > 1, "the cycle cost nutrient");
            helper.assertValueEqual(tier(block), "BASIC", "the tier it ran on");
            current[0] = reload(helper, kind, block);
            helper.assertValueEqual(tier(current[0]), "BASIC", "the tier after the load");
        }).thenWaitUntil(() -> helper.assertTrue(inLab(current[0]), "the loaded block is in the lab"))
                .thenExecute(() -> {
                    LabRolls rolls = RollGameTests.rolls(helper);
                    LabSpecimen block = current[0];
                    hub.storage().tank().clear();
                    helper.assertValueEqual(status(block), "RUNNING_DRY", "status of a Hardy block on a dry tank");
                    long mu = hub.energy().stored();
                    pass(rolls, start + 2);
                    helper.assertValueEqual(rolls.rolled(), 2L, "the Hardy specimen runs dry");
                    helper.assertValueEqual(rolls.succeeded(), 2L, "the dry cycle succeeded");
                    helper.assertTrue(hub.energy().stored() < mu, "the dry cycle took MU");
                    helper.assertValueEqual(hub.storage().tank().amount(), 0L, "no nutrient");
                    helper.assertValueEqual(block.nextRoll() - (start + 2), normal[0] * 2,
                            "the dry cycle at half speed");

                    // Too little nutrient for the cost counts as dry: none is taken.
                    long little = cost[0] - 1;
                    hub.storage().tank().set(FluidKey.of(NutrientFluids.of(MediumTier.BASIC).source().get()), little);
                    pass(rolls, start + 3);
                    helper.assertValueEqual(rolls.rolled(), 3L, "the cycle on too little nutrient");
                    helper.assertValueEqual(hub.storage().tank().amount(), little, "too little nutrient is left alone");
                    helper.assertValueEqual(block.nextRoll() - (start + 3), normal[0] * 2,
                            "the cycle on too little nutrient at half speed");

                    // A plain specimen pauses even though the block remembers a tier.
                    hub.storage().tank().clear();
                    setSpecimen(block, specimen(kind, 1, Set.of()));
                    block.traitRuns().paid(MediumTier.BASIC, false, 4);
                    helper.assertValueEqual(status(block), "NO_MEDIUM", "status of a plain specimen on a dry tank");
                    mu = hub.energy().stored();
                    int output = MineralVatGameTests.outputTotal(hub);
                    pass(rolls, start + 4);
                    helper.assertValueEqual(rolls.rolled(), 3L, "a plain specimen pauses on an empty tank");
                    helper.assertValueEqual(hub.energy().stored(), mu, "MU of the paused cycle");
                    helper.assertValueEqual(MineralVatGameTests.outputTotal(hub), output, "output of the paused cycle");
                }).thenSucceed();
    }

    /**
     * A Frugal and Hardy specimen: a cycle run dry pays no nutrient but counts for Frugal like any paid cycle (agreed:
     * Frugal counts every cycle that pays, in MU alone too). Wet, dry, wet, then the fourth is free: it is free only if
     * the dry cycle counted.
     */
    private static void frugalHardy(GameTestHelper helper, Kind kind) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 10_000, MU);
        place(helper, kind, specimen(kind, 1, Set.of(SpecimenTrait.FRUGAL, SpecimenTrait.HARDY)));
        long start = helper.getLevel().getGameTime() + 10;
        helper.startSequence().thenWaitUntil(() -> ready(helper, kind)).thenExecute(() -> {
            LabRolls rolls = RollGameTests.rolls(helper);
            long cost = paidNutrient(hub, rolls, start);
            helper.assertTrue(cost > 0, "the first cycle pays nutrient");
            long left = hub.storage().tank().amount();
            hub.storage().tank().clear();
            helper.assertValueEqual(paidNutrient(hub, rolls, start + 1), 0L, "the dry cycle pays no nutrient");
            helper.assertValueEqual(rolls.rolled(), 2L, "the dry cycle ran");
            helper.assertValueEqual(block(helper, kind).traitRuns().frugalCount(), 2, "the dry cycle counted");
            hub.storage().tank().set(FluidKey.of(NutrientFluids.of(MediumTier.BASIC).source().get()), left);
            helper.assertValueEqual(paidNutrient(hub, rolls, start + 2), cost, "the third cycle pays");
            helper.assertValueEqual(paidNutrient(hub, rolls, start + 3), 0L, "the fourth cycle is free");
            helper.assertValueEqual(paidNutrient(hub, rolls, start + 4), cost, "the fifth cycle pays");
        }).thenSucceed();
    }

    /** A specimen put into a block that held another starts with no Frugal count and no remembered tier. */
    private static void swapResets(GameTestHelper helper, Kind kind) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 10_000, MU);
        place(helper, kind, specimen(kind, 1, Set.of(SpecimenTrait.FRUGAL, SpecimenTrait.HARDY)));
        long start = helper.getLevel().getGameTime() + 10;
        helper.startSequence().thenWaitUntil(() -> ready(helper, kind)).thenExecute(() -> {
            LabRolls rolls = RollGameTests.rolls(helper);
            pass(rolls, start);
            pass(rolls, start + 1);
            LabSpecimen block = block(helper, kind);
            helper.assertValueEqual(block.traitRuns().frugalCount(), 2, "the count before the swap");
            helper.assertValueEqual(tier(block), "BASIC", "the tier before the swap");
            setSpecimen(block, specimen(kind, 2, Set.of(SpecimenTrait.FRUGAL, SpecimenTrait.HARDY)));
            helper.assertValueEqual(block.traitRuns().frugalCount(), 0, "the count after the swap");
            helper.assertValueEqual(tier(block), "none", "the tier after the swap");
            hub.storage().tank().clear();
            long rolled = rolls.rolled();
            pass(rolls, start + 2);
            helper.assertValueEqual(rolls.rolled(), rolled, "the new Hardy specimen has not run, so it waits");
        }).thenSucceed();
    }

    /**
     * A mineral culture whose one output has a 9 % chance per roll, with {@code traits.luckyMultiplier} 10: a Lucky
     * specimen gets 90 %, a plain one stays at 9 %. The pass's random is seeded from the world seed, so the counts over
     * {@value #LUCKY_PASSES} passes are noise around 4 (plain) and 36 (Lucky); the asserts sit more than four standard
     * deviations away from both (plain at most 12, Lucky at least 20).
     */
    private static void luckyMineral(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 16_000, MU);
        ResourceLocation target = MaxtechFarms.id("lucky_test");
        Map<ResourceLocation, JsonElement> original = MineralVatGameTests.loadedFiles(helper);
        Map<ResourceLocation, JsonElement> files = new HashMap<>(original);
        files.put(target,
                JsonParser.parseString("{\"specimen\": \"" + target
                        + "\", \"medium\": \"basic\", \"outputs\": [{\"item\": \"maxtech_farms:phosphorite\","
                        + " \"chance\": 0.09}]}"));
        MineralCultures.load(files);
        helper.setBlock(MINERAL, MineralVatContent.MINERAL_VAT.get());
        MineralVatGameTests.vat(helper, MINERAL).setSpecimen(luckySpecimen(target, Set.of()));
        long start = helper.getLevel().getGameTime() + 10;
        helper.startSequence().thenWaitUntil(() -> ready(helper, Kind.MINERAL_VAT)).thenExecute(() -> {
            try {
                LabRolls rolls = RollGameTests.rolls(helper);
                int plain = 0;
                for (int i = 0; i < LUCKY_PASSES; i++) {
                    pass(rolls, start + i);
                    plain += takeOutput(hub);
                }
                helper.assertValueEqual(rolls.succeeded(), (long) LUCKY_PASSES, "successes of the plain specimen");
                setSpecimen(block(helper, Kind.MINERAL_VAT), luckySpecimen(target, Set.of(SpecimenTrait.LUCKY)));
                int lucky = 0;
                for (int i = 0; i < LUCKY_PASSES; i++) {
                    pass(rolls, start + LUCKY_PASSES + i);
                    lucky += takeOutput(hub);
                }
                helper.assertTrue(plain <= 12, "the plain specimen's hits at 9 %: " + plain);
                helper.assertTrue(lucky >= 20, "the Lucky specimen's hits at 90 %: " + lucky);
            } finally {
                MineralCultures.load(original);
            }
        }).thenSucceed();
    }

    private static ItemStack luckySpecimen(ResourceLocation target, Set<SpecimenTrait> traits) {
        return SpecimenItem.of(new Specimen(SpecimenKind.MINERAL, target, 1, 1, 1, 1, traits));
    }

    /** The tier {@code block} last ran on, as its name; "none" for no tier. */
    private static String tier(LabSpecimen block) {
        MediumTier tier = block.traitRuns().lastMedium();
        return tier == null ? "none" : tier.name();
    }

    /** The state name of {@code block}'s status line. */
    private static String status(LabSpecimen block) {
        return switch (block) {
            case GelVat vat -> VatStatus.of(vat).name();
            case MineralVatBlockEntity vat -> MineralVatStatus.of(vat).name();
            case SoilTrayBlockEntity tray -> PlotStatus.of(tray).name();
            case StallBlockEntity stall -> StallStatus.of(stall).name();
            default -> throw new GameTestAssertException("no status for " + block);
        };
    }

    /** Runs one pass of the lab at {@code gameTime} with every specimen due. */
    private static void pass(LabRolls rolls, long gameTime) {
        rolls.setNextRolls(gameTime);
        rolls.runNow(gameTime);
    }

    /** Runs one pass at {@code gameTime}; the nutrient it took. */
    private static long paidNutrient(LabHubBlockEntity hub, LabRolls rolls, long gameTime) {
        long before = hub.storage().tank().amount();
        pass(rolls, gameTime);
        return before - hub.storage().tank().amount();
    }

    /** Whether the lab took the block and started its first cycle, so it rolls in the next pass. */
    private static void ready(GameTestHelper helper, Kind kind) {
        LabSpecimen block = block(helper, kind);
        helper.assertTrue(inLab(block), "the block is in the lab");
        helper.assertTrue(block.nextRoll() >= 0, "the first cycle started");
    }

    private static boolean inLab(LabSpecimen block) {
        Optional<LabNetwork> lab = switch (block) {
            case GelVat vat -> vat.lab();
            case MineralVatBlockEntity vat -> vat.lab();
            case RackPlot<?> plot -> plot.lab();
            default -> Optional.empty();
        };
        // A plot rolls only in its rack, which takes it again after a load.
        boolean inRack = !(block instanceof RackPlot<?> plot) || plot.rack() != null;
        return block.isAlive() && lab.isPresent() && inRack;
    }

    private static ItemStack specimen(Kind kind, int gain, Set<SpecimenTrait> traits) {
        SpecimenKind specimenKind = switch (kind) {
            case GEL_VAT -> SpecimenKind.MOB;
            case MINERAL_VAT -> SpecimenKind.MINERAL;
            case SOIL_PLOT -> SpecimenKind.CROP;
            case STALL -> SpecimenKind.ANIMAL;
        };
        ResourceLocation target = switch (kind) {
            case GEL_VAT, STALL -> ResourceLocation.withDefaultNamespace("cow");
            case MINERAL_VAT -> BedContent.specimen(MineralBed.PHOSPHORITE).id();
            case SOIL_PLOT -> ResourceLocation.withDefaultNamespace("wheat");
        };
        return SpecimenItem.of(new Specimen(specimenKind, target, 1, 1, gain, 1, traits));
    }

    private static void place(GameTestHelper helper, Kind kind, ItemStack specimen) {
        switch (kind) {
            case GEL_VAT -> RollGameTests.vatAt(helper, RollGameTests.VAT, null).setSpecimen(specimen);
            case MINERAL_VAT -> {
                helper.setBlock(MINERAL, MineralVatContent.MINERAL_VAT.get());
                MineralVatGameTests.vat(helper, MINERAL).setSpecimen(specimen);
            }
            case SOIL_PLOT -> SoilRackGameTests.rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP).setSpecimen(specimen);
            case STALL -> StallRowGameTests.rowWith(helper, specimen);
        }
    }

    private static LabSpecimen block(GameTestHelper helper, Kind kind) {
        return switch (kind) {
            case GEL_VAT -> RollGameTests.vat(helper, RollGameTests.VAT);
            case MINERAL_VAT -> MineralVatGameTests.vat(helper, MINERAL);
            case SOIL_PLOT -> SoilRackGameTests.tray(helper, PLOT);
            case STALL -> StallRowGameTests.stall(helper, PLOT);
        };
    }

    private static void setSpecimen(LabSpecimen block, ItemStack specimen) {
        switch (block) {
            case GelVat vat -> vat.setSpecimen(specimen);
            case MineralVatBlockEntity vat -> vat.setSpecimen(specimen);
            case RackPlot<?> plot -> plot.setSpecimen(specimen);
            default -> throw new GameTestAssertException("not a specimen block: " + block);
        }
    }

    private static LabSpecimen reload(GameTestHelper helper, Kind kind, LabSpecimen block) {
        return switch (block) {
            case GelVat vat -> RollGameTests.reload(helper, vat);
            case MineralVatBlockEntity vat -> MineralVatGameTests.reload(helper, vat);
            case SoilTrayBlockEntity tray -> SoilRackGameTests.reload(helper, tray);
            case StallBlockEntity stall -> StallRowGameTests.reload(helper, stall);
            default -> throw new GameTestAssertException("no reload for " + kind);
        };
    }
}
