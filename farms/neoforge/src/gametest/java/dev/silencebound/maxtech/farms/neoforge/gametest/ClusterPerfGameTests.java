package dev.silencebound.maxtech.farms.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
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
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.slf4j.Logger;

/**
 * The budget of a large mineral vat cluster (Farms PRD 13.2, FM7 item 6): 128 touching vats (16 x 8) joined to the lab
 * by one tube. One batched pass rolls all of them, each reading the shared slots and the bonus through its cluster;
 * building the cluster again after a vat at its corner goes or comes walks all 128. The hub is removed at the end so
 * the cluster rolls nothing in later batches.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class ClusterPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_42x4x27");
    private static final String PASS = "perf_farms_mineral_cluster_pass";
    private static final String REBUILD = "perf_farms_mineral_cluster_rebuild";
    private static final BlockPos HUB = new BlockPos(0, 1, 0);
    private static final BlockPos TUBE = new BlockPos(1, 1, 0);
    private static final int LENGTH = 16;
    private static final int DEPTH = 8;
    private static final int VATS = LENGTH * DEPTH;
    private static final BlockPos CORNER = new BlockPos(2 + LENGTH - 1, 1, DEPTH - 1);
    private static final int ROUNDS = 5;
    /** Median time of one batched pass rolling 128 clustered vats into the hub, costs and transaction included. */
    private static final long PASS_BUDGET_NANOS = 3_000_000;
    /** Median time of removing or placing the corner vat and building the cluster of 128 again. */
    private static final long REBUILD_BUDGET_NANOS = 2_000_000;

    private ClusterPerfGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(PASS),
                () -> (Consumer<GameTestHelper>) ClusterPerfGameTests::pass);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(PASS),
                new FarmsConfigEnvironment(PASS, "success.curve;success.maxPercent", "1=100;100"));
        event.registerTest(MaxtechFarms.id(PASS),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(PASS)),
                        new TestData<>(environment, STRUCTURE, 400, 0, true)));
    }

    /** One batched pass over 128 clustered vats, every vat rolled, within the budget; then the rebuild's budget. */
    private static void pass(GameTestHelper helper) {
        LabHubBlockEntity hub = build(helper);
        MineralVatBlockEntity first = MineralVatGameTests.vat(helper, new BlockPos(2, 1, 0));
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(lab(helper).specimenCount(), VATS, "vats in the lab");
            helper.assertTrue(first.nextRoll() >= 0, "a cycle started");
        }).thenExecute(() -> {
            helper.assertValueEqual(first.cluster().size(), VATS, "one cluster");
            helper.assertValueEqual(first.clusterBonusPercent(), 10, "the capped bonus");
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
                    helper.assertValueEqual(rolls.rolled() - before, (long) VATS, "vats rolled in one pass");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            16_000L - VATS * FarmsServerConfig.mineralsNutrientPerCycle(), "nutrient for one pass");
                }
                return median(times, PASS);
            }, median -> "one pass over " + VATS + " clustered vats takes " + millis(median) + " ms, over the "
                    + millis(PASS_BUDGET_NANOS) + " ms budget");
            PerfBudget.measureUnder(helper, REBUILD, REBUILD_BUDGET_NANOS, () -> {
                long[] times = new long[2 * ROUNDS];
                for (int round = 0; round < times.length; round++) {
                    boolean remove = round % 2 == 0;
                    long start = System.nanoTime();
                    if (remove) {
                        helper.setBlock(CORNER, Blocks.AIR);
                    } else {
                        MineralVatGameTests.mineralVat(helper, CORNER, MineralBed.PHOSPHORITE);
                    }
                    int size = first.cluster().size();
                    times[round] = System.nanoTime() - start;
                    helper.assertValueEqual(size, remove ? VATS - 1 : VATS, "the cluster after round " + round);
                }
                return median(times, REBUILD);
            }, median -> "building a cluster of " + VATS + " again takes " + millis(median) + " ms, over the "
                    + millis(REBUILD_BUDGET_NANOS) + " ms budget");
            helper.setBlock(HUB, Blocks.AIR);
        }).thenSucceed();
    }

    /** The hub, one tube and 128 phosphorite vats at y 1, the first beside the tube. */
    private static LabHubBlockEntity build(GameTestHelper helper) {
        helper.setBlock(HUB, FarmsContent.LAB_HUB.get());
        LabHubBlockEntity hub = GameTestHelpers.getBlockEntity(helper, HUB, LabHubBlockEntity.class);
        refill(hub);
        helper.setBlock(TUBE, LabTubes.TUBE.block().get());
        for (int x = 0; x < LENGTH; x++) {
            for (int z = 0; z < DEPTH; z++) {
                MineralVatGameTests.mineralVat(helper, new BlockPos(2 + x, 1, z), MineralBed.PHOSPHORITE);
            }
        }
        return hub;
    }

    private static void refill(LabHubBlockEntity hub) {
        hub.storage().tank().set(FluidKey.of(NutrientFluids.BASIC_SOURCE.get()), 16_000);
        hub.energy().setStored(100_000);
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, ItemStack.EMPTY);
        }
    }

    private static long median(long[] times, String name) {
        Arrays.sort(times);
        long median = times[times.length / 2];
        LOGGER.info("{}: {} vats, median {} ms.", name, VATS, millis(median));
        return median;
    }

    private static LabNetwork lab(GameTestHelper helper) {
        return LabNetwork.at(helper.getLevel(), helper.absolutePos(TUBE))
                .orElseThrow(() -> new GameTestAssertException("no lab network"));
    }

    private static String millis(long nanos) {
        return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000.0);
    }
}
