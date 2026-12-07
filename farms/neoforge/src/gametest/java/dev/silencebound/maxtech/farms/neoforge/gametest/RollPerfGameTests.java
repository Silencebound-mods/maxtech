package dev.silencebound.maxtech.farms.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.FarmsTasks;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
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
 * Budgets for a lab with many specimens (Farms PRD 13.2): one batched pass rolls 128 gel vats (or 64 gel and 64 mineral
 * vats) into the hub, and the same lab between cycles costs its task group nothing, batch upgrades in every vat or not.
 * Each test has its own environment batch, so no other Farms test shares the task group while it measures; the lab is
 * taken apart at the end so it rolls nothing in later batches.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class RollPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_42x4x27");
    private static final String BATCH = "perf_farms_rolls_batch";
    private static final String MODES = "perf_farms_rolls_modes";
    private static final String IDLE = "perf_farms_rolls_idle";
    private static final String BATCH_X8 = "perf_farms_rolls_batch_x8";
    private static final String BATCH_X8_YIELD = "perf_farms_rolls_batch_x8_yield4";
    private static final String MIXED = "perf_farms_rolls_mixed";
    /** The server's yield multiplier in the yield case: four times the table rolls of batch x8. */
    private static final int YIELD = 4;
    /** Batch upgrade III: eight kills per cycle. */
    private static final int BATCH_TIER = 3;
    private static final BlockPos HUB = new BlockPos(0, 1, 0);
    /** Branches of tubes along x, at these z, each with a vat on both sides. */
    private static final int[] BRANCHES = {1, 4, 7, 10};
    private static final int BRANCH_LENGTH = 16;
    private static final int VATS = BRANCHES.length * BRANCH_LENGTH * 2;
    private static final int ROUNDS = 5;
    private static final int MEASURED_TICKS = 200;
    /** Median time of one batched pass rolling 128 cow specimens into the hub, costs and transaction included. */
    private static final long BATCH_BUDGET_NANOS = 3_000_000;
    /** The same pass at four times the kills from limits.yieldMultiplier: four times the batch budget. */
    private static final long YIELD_BUDGET_NANOS = YIELD * BATCH_BUDGET_NANOS;
    /** Mean Farms task group time per tick while 128 specimens wait for their next cycle. */
    private static final long IDLE_BUDGET_NANOS = 20_000;
    private static final int SETTLE_TICKS = 40;

    private RollPerfGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(BATCH), () -> (Consumer<GameTestHelper>) RollPerfGameTests::batch);
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(IDLE), () -> (Consumer<GameTestHelper>) RollPerfGameTests::idle);
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(MODES), () -> (Consumer<GameTestHelper>) RollPerfGameTests::modes);
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(BATCH_X8), () -> (Consumer<GameTestHelper>) RollPerfGameTests::batchX8);
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(BATCH_X8_YIELD), () -> (Consumer<GameTestHelper>) RollPerfGameTests::batchX8Yield);
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(MIXED), () -> (Consumer<GameTestHelper>) RollPerfGameTests::mixed);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        register(event, BATCH, 400);
        register(event, IDLE, SETTLE_TICKS + 2 * (MEASURED_TICKS + 1) + 200);
        register(event, MIXED, 400);
        // A cheaper roll, so one pass of 128 vats on mixed rates fits the hub's tank.
        register(event, MODES, 400, new FarmsConfigEnvironment(MODES,
                "success.curve;success.maxPercent;rolls.nutrientPerRoll;research.mode", "1=100;100;40;tree"));
        // Cheaper kills, so one pass of 128 vats at eight kills each fits the hub's tank and MU store.
        register(event, BATCH_X8, 400,
                new FarmsConfigEnvironment(BATCH_X8,
                        "success.curve;success.maxPercent;rolls.nutrientPerRoll;rolls.muPerRoll;research.mode",
                        "1=100;100;10;50;tree"));
        register(event, BATCH_X8_YIELD, 400,
                new FarmsConfigEnvironment(BATCH_X8_YIELD,
                        "success.curve;success.maxPercent;rolls.nutrientPerRoll;rolls.muPerRoll;limits.yieldMultiplier"
                                + ";research.mode",
                        "1=100;100;10;50;" + YIELD + ".0;tree"));
    }

    private static void register(RegisterGameTestsEvent event, String name, int maxTicks) {
        register(event, name, maxTicks,
                new FarmsConfigEnvironment(name, "success.curve;success.maxPercent;research.mode", "1=100;100;tree"));
    }

    private static void register(RegisterGameTestsEvent event, String name, int maxTicks,
            FarmsConfigEnvironment config) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name), config);
        event.registerTest(MaxtechFarms.id(name),
                new FunctionGameTestInstance(
                        ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                                MaxtechFarms.id(name)),
                        new TestData<>(environment, STRUCTURE, maxTicks, 0, true)));
    }

    /** One batched pass over 128 specimens: every specimen rolls, the cost is exact, within the budget. */
    private static void batch(GameTestHelper helper) {
        LabHubBlockEntity hub = build(helper);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(lab(helper).specimenCount(), VATS, "vats in the lab");
            helper.assertTrue(hub.nextRoll() >= 0, "a cycle started");
        }).thenExecute(() -> {
            LabRolls rolls = lab(helper).rolls();
            PerfBudget.measureUnder(helper, BATCH, BATCH_BUDGET_NANOS, () -> {
                long[] times = new long[ROUNDS];
                for (int round = 0; round < ROUNDS; round++) {
                    refill(hub);
                    long now = helper.getLevel().getGameTime();
                    rolls.setNextRolls(now);
                    long before = rolls.rolled();
                    long start = System.nanoTime();
                    rolls.runNow(now);
                    times[round] = System.nanoTime() - start;
                    helper.assertValueEqual(rolls.rolled() - before, (long) VATS, "specimens rolled in one pass");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            16_000L - VATS * FarmsServerConfig.rollsNutrientPerRoll(), "nutrient for one pass");
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= VATS, "every cow dropped beef");
                }
                Arrays.sort(times);
                long median = times[ROUNDS / 2];
                LOGGER.info("{}: {} specimens, median pass {} ms (budget {} ms).", BATCH, VATS, millis(median),
                        millis(BATCH_BUDGET_NANOS));
                return median;
            }, median -> "one pass over " + VATS + " specimens takes " + millis(median) + " ms, over the "
                    + millis(BATCH_BUDGET_NANOS) + " ms budget");
            tearDown(helper);
        }).thenSucceed();
    }

    /**
     * One batched pass over 64 gel vats and 64 mineral vats (phosphorite cultures): every specimen rolls, each kind
     * pays its own price, within the batch budget.
     */
    private static void mixed(GameTestHelper helper) {
        LabHubBlockEntity hub = build(helper, new ArrayList<>(), true);
        long nutrient = VATS / 2
                * (FarmsServerConfig.rollsNutrientPerRoll() + FarmsServerConfig.mineralsNutrientPerCycle());
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(lab(helper).specimenCount(), VATS, "specimen blocks in the lab");
            helper.assertTrue(hub.nextRoll() >= 0, "a cycle started");
        }).thenExecute(() -> {
            LabRolls rolls = lab(helper).rolls();
            PerfBudget.measureUnder(helper, MIXED, BATCH_BUDGET_NANOS, () -> {
                long[] times = new long[ROUNDS];
                for (int round = 0; round < ROUNDS; round++) {
                    refill(hub);
                    long now = helper.getLevel().getGameTime();
                    rolls.setNextRolls(now);
                    long before = rolls.rolled();
                    long start = System.nanoTime();
                    rolls.runNow(now);
                    times[round] = System.nanoTime() - start;
                    helper.assertValueEqual(rolls.rolled() - before, (long) VATS, "specimens rolled in one pass");
                    helper.assertValueEqual(16_000L - hub.storage().tank().amount(), nutrient, "nutrient for one pass");
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= VATS / 2, "every cow dropped beef");
                    helper.assertTrue(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()) >= VATS / 2,
                            "every culture gave phosphorite");
                }
                Arrays.sort(times);
                long median = times[ROUNDS / 2];
                LOGGER.info("{}: {} specimens of two kinds, median pass {} ms (budget {} ms).", MIXED, VATS,
                        millis(median), millis(BATCH_BUDGET_NANOS));
                return median;
            }, median -> "one pass over " + VATS + " specimens of two kinds takes " + millis(median) + " ms, over the "
                    + millis(BATCH_BUDGET_NANOS) + " ms budget");
            tearDown(helper);
        }).thenSucceed();
    }

    /**
     * One batched pass over 128 specimens on Normal, Boost and Auto in turn: each pays the nutrient of the rate its
     * cycle ran at, within the batch budget.
     */
    private static void modes(GameTestHelper helper) {
        List<GelVat> vats = new ArrayList<>();
        LabHubBlockEntity hub = build(helper, vats);
        RateMode[] modes = RateMode.values();
        for (int i = 0; i < vats.size(); i++) {
            vats.get(i).setRateMode(modes[i % modes.length]);
        }
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(lab(helper).specimenCount(), VATS, "vats in the lab");
            helper.assertTrue(hub.nextRoll() >= 0, "a cycle started");
        }).thenExecute(() -> {
            LabRolls rolls = lab(helper).rolls();
            PerfBudget.measureUnder(helper, MODES, BATCH_BUDGET_NANOS, () -> {
                long[] times = new long[ROUNDS];
                for (int round = 0; round < ROUNDS; round++) {
                    refill(hub);
                    long expected = 0;
                    int boosted = 0;
                    for (GelVat vat : vats) {
                        expected += CycleNumbers.nutrientPerCycle(DangerClass.I, vat.isBoosting(), 1, 1);
                        boosted += vat.isBoosting() ? 1 : 0;
                    }
                    helper.assertTrue(boosted > 0 && boosted < VATS, "mixed rates, " + boosted + " boosted");
                    long now = helper.getLevel().getGameTime();
                    rolls.setNextRolls(now);
                    long before = rolls.rolled();
                    long start = System.nanoTime();
                    rolls.runNow(now);
                    times[round] = System.nanoTime() - start;
                    helper.assertValueEqual(rolls.rolled() - before, (long) VATS, "specimens rolled in one pass");
                    helper.assertValueEqual(16_000L - hub.storage().tank().amount(), expected, "nutrient for one pass");
                }
                Arrays.sort(times);
                long median = times[ROUNDS / 2];
                LOGGER.info("{}: {} specimens on mixed rates, median pass {} ms (budget {} ms).", MODES, VATS,
                        millis(median), millis(BATCH_BUDGET_NANOS));
                return median;
            }, median -> "one pass over " + VATS + " specimens on mixed rates takes " + millis(median)
                    + " ms, over the " + millis(BATCH_BUDGET_NANOS) + " ms budget");
            tearDown(helper);
        }).thenSucceed();
    }

    /**
     * One batched pass over 128 specimens with batch upgrade III: every specimen rolls eight kills, the cost is exact
     * (eight kills each), within the batch budget. The drops that overflow the hub are counted and cleared outside the
     * measured run.
     */
    private static void batchX8(GameTestHelper helper) {
        batchX8(helper, BATCH_X8, 1, BATCH_BUDGET_NANOS);
    }

    /**
     * {@link #batchX8} with limits.yieldMultiplier at 4: 32 table rolls per cow at the cost of 8 kills, charged as four
     * slices per vat of the task group's budget.
     */
    private static void batchX8Yield(GameTestHelper helper) {
        batchX8(helper, BATCH_X8_YIELD, YIELD, YIELD_BUDGET_NANOS);
    }

    private static void batchX8(GameTestHelper helper, String name, int factor, long budget) {
        List<GelVat> vats = new ArrayList<>();
        LabHubBlockEntity hub = build(helper, vats);
        for (GelVat vat : vats) {
            vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, BATCH_TIER));
        }
        int kills = FarmsServerConfig.upgradesBatchKills(BATCH_TIER);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(lab(helper).specimenCount(), VATS, "vats in the lab");
            helper.assertTrue(hub.nextRoll() >= 0, "a cycle started");
        }).thenExecute(() -> {
            LabRolls rolls = lab(helper).rolls();
            PerfBudget.measureUnder(helper, name, budget, () -> {
                long[] times = new long[ROUNDS];
                for (int round = 0; round < ROUNDS; round++) {
                    refill(hub);
                    long now = helper.getLevel().getGameTime();
                    rolls.setNextRolls(now);
                    long before = rolls.rolled();
                    long slicesBefore = rolls.slicesSpent();
                    long start = System.nanoTime();
                    rolls.runNow(now);
                    times[round] = System.nanoTime() - start;
                    helper.assertValueEqual(rolls.rolled() - before, (long) VATS, "specimens rolled in one pass");
                    helper.assertValueEqual(16_000L - hub.storage().tank().amount(),
                            (long) VATS * kills * FarmsServerConfig.rollsNutrientPerRoll(), "nutrient for one pass");
                    helper.assertValueEqual(100_000L - hub.energy().stored(),
                            (long) VATS * kills * FarmsServerConfig.rollsMuPerRoll(), "MU for one pass");
                    helper.assertValueEqual(rolls.slicesSpent() - slicesBefore, (long) VATS * factor,
                            "slices charged for the pass");
                    int beef = drainBeef(hub);
                    helper.assertTrue(beef >= VATS * kills * factor,
                            kills * factor + " kills of every cow, got " + beef + " beef");
                }
                Arrays.sort(times);
                long median = times[ROUNDS / 2];
                LOGGER.info("{}: {} specimens at {} kills, median pass {} ms (budget {} ms).", name, VATS,
                        kills * factor, millis(median), millis(budget));
                return median;
            }, median -> "one pass over " + VATS + " specimens at " + kills * factor + " kills takes " + millis(median)
                    + " ms, over the " + millis(budget) + " ms budget");
            tearDown(helper);
        }).thenSucceed();
    }

    /** Counts the beef in the hub's output and roll overflow, emptying both. */
    private static int drainBeef(LabHubBlockEntity hub) {
        int beef = 0;
        while (true) {
            beef += RollGameTests.count(hub, Items.BEEF);
            for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
                hub.storage().slots().set(slot, ItemStack.EMPTY);
            }
            if (!hub.storage().hasRollOverflow()) {
                return beef;
            }
            hub.storage().flushRollOverflow();
        }
    }

    /** 128 specimens with batch upgrades between cycles: the lab's task and the group run nothing. */
    private static void idle(GameTestHelper helper) {
        List<GelVat> vats = new ArrayList<>();
        LabHubBlockEntity hub = build(helper, vats);
        for (GelVat vat : vats) {
            vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, BATCH_TIER));
        }
        TaskGroup group = FarmsTasks.group(helper.getLevel());
        long[] total = new long[1];
        long[] lastRuns = new long[1];
        long[] labRuns = new long[1];
        int[] measured = new int[1];
        PerfBudget.TickMeasurement measurement = PerfBudget.TickMeasurement.of(() -> {
            total[0] = 0;
            measured[0] = 0;
            lastRuns[0] = group.runs();
            labRuns[0] = lab(helper).rolls().runs();
        }, () -> {
            long runs = group.runs();
            if (runs != lastRuns[0]) {
                total[0] += group.lastPassNanos();
                lastRuns[0] = runs;
            }
            measured[0]++;
        }, () -> {
            long mean = total[0] / Math.max(1, measured[0]);
            long ran = lab(helper).rolls().runs() - labRuns[0];
            LOGGER.info(
                    "{}: {} specimens between cycles, {} lab runs in {} ticks; mean group time {} ms (budget {} ms).",
                    IDLE, VATS, ran, measured[0], millis(mean), millis(IDLE_BUDGET_NANOS));
            helper.assertValueEqual(ran, 0L, "runs of a lab between cycles");
            return mean;
        });
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(lab(helper).specimenCount(), VATS, "vats in the lab");
            helper.assertTrue(hub.nextRoll() >= 0, "a cycle started");
        }).thenExecute(() -> lab(helper).rolls().setNextRolls(helper.getLevel().getGameTime() + 100_000))
                .thenExecute(() -> lab(helper).rolls().wake()).thenIdle(SETTLE_TICKS)
                .thenWaitUntil(PerfBudget.measureTicks(helper, IDLE, MEASURED_TICKS, IDLE_BUDGET_NANOS, measurement,
                        mean -> VATS + " specimens between cycles take " + millis(mean) + " ms per tick, over the "
                                + millis(IDLE_BUDGET_NANOS) + " ms budget"))
                .thenExecute(() -> tearDown(helper)).thenSucceed();
    }

    /**
     * A hub at {@link #HUB}, a spine of tubes along z at x 0 and four branches along x, each with 16 vats on both sides
     * holding a cow specimen; the hub full of medium and MU.
     */
    private static LabHubBlockEntity build(GameTestHelper helper) {
        return build(helper, new ArrayList<>());
    }

    /** {@link #build(GameTestHelper)}, adding the vats to {@code vats}. */
    private static LabHubBlockEntity build(GameTestHelper helper, List<GelVat> vats) {
        return build(helper, vats, false);
    }

    /**
     * {@link #build(GameTestHelper, List)}; with {@code mixed}, the vat below or above each tube block is a mineral vat
     * with a phosphorite culture instead, so half the specimens are of each kind.
     */
    private static LabHubBlockEntity build(GameTestHelper helper, List<GelVat> vats, boolean mixed) {
        helper.setBlock(HUB, FarmsContent.LAB_HUB.get());
        LabHubBlockEntity hub = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, HUB,
                LabHubBlockEntity.class);
        refill(hub);
        int last = BRANCHES[BRANCHES.length - 1];
        for (int z = 1; z <= last; z++) {
            helper.setBlock(new BlockPos(0, 1, z), LabTubes.TUBE.block().get());
        }
        ItemStack cow = RollGameTests.specimen("cow");
        int first = vats.size();
        for (int z : BRANCHES) {
            for (int x = 1; x <= BRANCH_LENGTH; x++) {
                helper.setBlock(new BlockPos(x, 1, z), LabTubes.TUBE.block().get());
                // Two one-block vats per tube block, none touching another (touching cages are one vat): south and
                // below the tube on odd blocks, north and above it on even ones.
                boolean odd = x % 2 == 1;
                vats.add(
                        RollGameTests.vatAt(helper, odd ? new BlockPos(x, 1, z + 1) : new BlockPos(x, 1, z - 1), null));
                BlockPos second = odd ? new BlockPos(x, 0, z) : new BlockPos(x, 2, z);
                if (mixed) {
                    MineralVatGameTests.mineralVat(helper, second, MineralBed.PHOSPHORITE);
                } else {
                    vats.add(RollGameTests.vatAt(helper, second, null));
                }
            }
        }
        // Research is on in these batches: the vats belong to a player whose team has the batch upgrades, so every
        // pass asks the gates as a real base's does.
        UUID owner = UUID.randomUUID();
        ResearchState team = Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, owner);
        Research.grant(team, MaxtechFarms.id("mobs/output_2"));
        Research.grant(team, MaxtechFarms.id("mobs/output_3"));
        for (int i = first; i < vats.size(); i++) {
            vats.get(i).setOwner(GelVat.ownedBy(owner));
            vats.get(i).setSpecimen(cow);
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

    /** Removes the hub, so the 128 specimens roll nothing in later batches. */
    private static void tearDown(GameTestHelper helper) {
        helper.setBlock(HUB, Blocks.AIR);
    }

    private static LabNetwork lab(GameTestHelper helper) {
        LabNetwork lab = LabNetwork.at(helper.getLevel(), helper.absolutePos(new BlockPos(0, 1, 1))).orElse(null);
        if (lab == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no lab network");
        }
        return lab;
    }

    private static String millis(long nanos) {
        return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000.0);
    }
}
