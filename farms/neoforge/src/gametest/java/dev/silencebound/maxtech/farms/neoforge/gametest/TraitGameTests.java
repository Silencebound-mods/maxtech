package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.rack.RackPlot;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.vat.GelVat;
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
        }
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
     * A Hardy specimen that never ran waits on an empty tank; once it ran on medium the block remembers the tier. With
     * the tank emptied a plain specimen in the block pauses (no cycle, no MU), and a Hardy one runs dry: MU only, no
     * nutrient, a success, its next cycle at {@code traits.hardySpeedPercent} (50 here) of the speed.
     */
    private static void hardy(GameTestHelper helper, Kind kind) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 0, MU);
        place(helper, kind, specimen(kind, 1, Set.of(SpecimenTrait.HARDY)));
        long start = helper.getLevel().getGameTime() + 10;
        helper.startSequence().thenWaitUntil(() -> ready(helper, kind)).thenExecute(() -> {
            LabRolls rolls = RollGameTests.rolls(helper);
            pass(rolls, start);
            helper.assertValueEqual(rolls.rolled(), 0L, "a Hardy block that never ran waits on an empty tank");
            helper.assertValueEqual(hub.energy().stored(), MU, "MU before the block ran");
            hub.storage().tank().set(FluidKey.of(NutrientFluids.of(MediumTier.BASIC).source().get()), 1000);
            pass(rolls, start + 1);
            helper.assertValueEqual(rolls.rolled(), 1L, "the cycle on medium");
            LabSpecimen block = block(helper, kind);
            long normal = block.nextRoll() - (start + 1);
            helper.assertValueEqual(block.traitRuns().lastMedium(), MediumTier.BASIC, "the tier it ran on");

            setSpecimen(block, specimen(kind, 1, Set.of()));
            hub.storage().tank().clear();
            long mu = hub.energy().stored();
            int output = MineralVatGameTests.outputTotal(hub);
            pass(rolls, start + 2);
            helper.assertValueEqual(rolls.rolled(), 1L, "a plain specimen pauses on an empty tank");
            helper.assertValueEqual(hub.energy().stored(), mu, "MU of the paused cycle");
            helper.assertValueEqual(MineralVatGameTests.outputTotal(hub), output, "output of the paused cycle");
            helper.assertValueEqual(block.nextRoll() - (start + 2), normal, "the paused block's next cycle");

            setSpecimen(block, specimen(kind, 1, Set.of(SpecimenTrait.HARDY)));
            pass(rolls, start + 3);
            helper.assertValueEqual(rolls.rolled(), 2L, "the Hardy specimen runs dry");
            helper.assertValueEqual(rolls.succeeded(), 2L, "the dry cycle succeeded");
            helper.assertTrue(hub.energy().stored() < mu, "the dry cycle took MU");
            helper.assertValueEqual(hub.storage().tank().amount(), 0L, "no nutrient");
            helper.assertValueEqual(block.nextRoll() - (start + 3), normal * 2, "the dry cycle at half speed");
        }).thenSucceed();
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
