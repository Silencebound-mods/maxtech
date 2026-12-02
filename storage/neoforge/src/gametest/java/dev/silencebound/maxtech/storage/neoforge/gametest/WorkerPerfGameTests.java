package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.network.NetworkGraph;
import dev.silencebound.maxtech.lib.api.network.NetworkManager;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.schedule.LevelTasks;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * 200 idle interface workers (recipe book PR 5, PRD 8.1): a 20 by 10 grid of interface blocks on a cable floor, each
 * with a furnace above it, so each is one registered worker (its other neighbours are cable and interfaces, which are
 * no machines). With no batch in flight their tasks sleep without a timer, so the scheduler barely runs them and the
 * mean time per tick of the level's task scheduler plus the storage network's tick stays under the idle providers'
 * budget. Own batch.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class WorkerPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final String IDLE = "perf_storage_idle_workers";
    private static final int COLUMNS = 20;
    private static final int ROWS = 10;
    private static final int WARMUP_TICKS = 100;
    private static final int MEASURED_TICKS = 200;
    /** Mean scheduler and network time per tick, as for 200 idle providers. */
    private static final long IDLE_BUDGET_NANOS = 20_000;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        StorageTests.function(IDLE, StorageTestEnvironment.clearing(WorkerPerfGameTests::idleWorkers));
    }

    private WorkerPerfGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        ResourceLocation id = MaxtechStorage.id(IDLE);
        event.registerTest(id,
                new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                        new TestData<>(event.registerEnvironment(id, StorageTestEnvironment.roomy("", "", true)),
                                STRUCTURE, WARMUP_TICKS + 2 * (MEASURED_TICKS + 1) + 300, 0, true)));
    }

    private static void idleWorkers(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 100_000);
        NetworkGameTests.device(helper, new BlockPos(1, 1, 2));
        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                BlockPos floor = new BlockPos(2 + column, 1, 1 + row);
                ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(floor),
                        CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
                helper.setBlock(floor.above(), InterfaceContent.INTERFACE.get());
                helper.setBlock(floor.above(2), Blocks.FURNACE);
            }
        }
        NetworkGraph graph = NetworkManager.get(helper.getLevel()).graph(StorageNetworks.TYPE);
        long[] total = new long[1];
        int[] measured = new int[1];
        long[] runsAtStart = new long[1];
        helper.startSequence().thenWaitUntil(() -> {
            NetworkState network = NetworkGameTests.state(helper, controller);
            helper.assertValueEqual(network.deviceCount(), COLUMNS * ROWS + 2, "devices in the network");
            helper.assertValueEqual(network.recipes().workers().size(), COLUMNS * ROWS, "workers registered");
        }).thenIdle(WARMUP_TICKS).thenWaitUntil(PerfBudget.measureTicks(helper, IDLE, MEASURED_TICKS, IDLE_BUDGET_NANOS,
                PerfBudget.TickMeasurement.of(() -> {
                    total[0] = 0;
                    measured[0] = 0;
                    runsAtStart[0] = NetworkGameTests.taskRuns(NetworkGameTests.state(helper, controller));
                }, () -> {
                    long tasks = LevelTasks.lastTickNanos(helper.getLevel());
                    long network = graph.lastTickNanos();
                    if (tasks >= 0 && network >= 0) {
                        total[0] += tasks + network;
                        measured[0]++;
                    }
                }, () -> {
                    helper.assertTrue(measured[0] > MEASURED_TICKS / 2, "only " + measured[0] + " ticks timed");
                    long mean = total[0] / measured[0];
                    long ran = NetworkGameTests.taskRuns(NetworkGameTests.state(helper, controller)) - runsAtStart[0];
                    LOGGER.info("{}: {} idle workers, {} task runs in {} ticks, {} ms per tick (budget {} ms).", IDLE,
                            COLUMNS * ROWS, ran, MEASURED_TICKS, mean / 1e6, IDLE_BUDGET_NANOS / 1e6);
                    helper.assertTrue(ran <= 10, ran + " runs: idle workers are not sleeping");
                    return mean;
                }), mean -> "200 idle workers take " + mean / 1e6 + " ms per tick")).thenSucceed();
    }
}
