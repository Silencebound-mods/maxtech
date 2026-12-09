package dev.silencebound.maxtech.farms.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.slf4j.Logger;

/**
 * The budget of a large soil rack in a lab (Farms PRD 13.2): one batched pass rolls all 128 wheat plots of an 8 x 8
 * rack on two layers into the hub, each plot its crop's loot table. The test has its own environment batch; the hub is
 * removed at the end so the rack rolls nothing in later batches.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class SoilRackPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_42x4x27");
    private static final String PASS = "perf_farms_soil_rack_pass";
    private static final BlockPos HUB = new BlockPos(0, 1, 0);
    private static final BlockPos TUBE = new BlockPos(1, 1, 0);
    private static final BlockPos CONTROLLER = new BlockPos(2, 1, 0);
    private static final int SIDE = 8;
    private static final int LAYERS = 2;
    private static final int PLOTS = SIDE * SIDE * LAYERS;
    private static final int ROUNDS = 5;
    /** Median time of one batched pass rolling 128 wheat plots into the hub, costs and transaction included. */
    private static final long PASS_BUDGET_NANOS = 3_000_000;

    private SoilRackPerfGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(PASS),
                () -> (Consumer<GameTestHelper>) SoilRackPerfGameTests::pass);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(PASS),
                new FarmsConfigEnvironment(PASS, "success.curve;success.maxPercent;research.mode", "1=100;100;tree"));
        event.registerTest(MaxtechFarms.id(PASS),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(PASS)),
                        new TestData<>(environment, STRUCTURE, 400, 0, true)));
    }

    /** One batched pass over 128 plots: every plot rolls, the cost is exact, within the budget. */
    private static void pass(GameTestHelper helper) {
        LabHubBlockEntity hub = build(helper);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(lab(helper).specimenCount(), PLOTS, "plots in the lab");
            helper.assertTrue(hub.nextRoll() >= 0, "a cycle started");
        }).thenExecute(() -> {
            LabRolls rolls = lab(helper).rolls();
            PerfBudget.measureUnder(helper, PASS, PASS_BUDGET_NANOS, () -> {
                long[] times = new long[ROUNDS];
                for (int round = 0; round < ROUNDS; round++) {
                    refill(hub);
                    long now = helper.getLevel().getGameTime();
                    rolls.setNextRolls(now);
                    long before = rolls.rolled();
                    long start = System.nanoTime();
                    rolls.runNow(now);
                    times[round] = System.nanoTime() - start;
                    helper.assertValueEqual(rolls.rolled() - before, (long) PLOTS, "plots rolled in one pass");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            16_000L - PLOTS * FarmsServerConfig.cropsNutrientPerCycle(), "nutrient for one pass");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.WHEAT), PLOTS, "every plot gave wheat");
                }
                Arrays.sort(times);
                long median = times[ROUNDS / 2];
                LOGGER.info("{}: {} plots, median pass {} ms (budget {} ms).", PASS, PLOTS, millis(median),
                        millis(PASS_BUDGET_NANOS));
                return median;
            }, median -> "one pass over " + PLOTS + " plots takes " + millis(median) + " ms, over the "
                    + millis(PASS_BUDGET_NANOS) + " ms budget");
            helper.setBlock(HUB, Blocks.AIR);
        }).thenSucceed();
    }

    /** The hub, a tube, the controller and the rack: trays at y 1 and 3, posts between them, wheat in every tray. */
    private static LabHubBlockEntity build(GameTestHelper helper) {
        helper.setBlock(HUB, FarmsContent.LAB_HUB.get());
        LabHubBlockEntity hub = GameTestHelpers.getBlockEntity(helper, HUB, LabHubBlockEntity.class);
        refill(hub);
        helper.setBlock(TUBE, LabTubes.TUBE.block().get());
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        for (int layer = 0; layer < LAYERS; layer++) {
            for (int x = 0; x < SIDE; x++) {
                for (int z = 0; z < SIDE; z++) {
                    BlockPos tray = new BlockPos(3 + x, 1 + 2 * layer, z);
                    helper.setBlock(tray, SoilRackContent.SOIL_TRAY.get());
                    if (layer < LAYERS - 1) {
                        helper.setBlock(tray.above(), SoilRackContent.RACK_POST.get());
                    }
                    SoilRackGameTests.withPlant(SoilRackGameTests.tray(helper, tray), Blocks.WHEAT, SpecimenKind.CROP);
                }
            }
        }
        SoilRackControllerBlockEntity controller = SoilRackGameTests.controller(helper, CONTROLLER);
        helper.assertValueEqual(controller.plots().size(), PLOTS, "plots in the rack");
        return hub;
    }

    private static void refill(LabHubBlockEntity hub) {
        hub.storage().tank().set(FluidKey.of(NutrientFluids.BASIC_SOURCE.get()), 16_000);
        hub.energy().setStored(100_000);
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, ItemStack.EMPTY);
        }
    }

    private static LabNetwork lab(GameTestHelper helper) {
        return LabNetwork.at(helper.getLevel(), helper.absolutePos(TUBE))
                .orElseThrow(() -> new GameTestAssertException("no lab network"));
    }

    private static String millis(long nanos) {
        return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000.0);
    }
}
