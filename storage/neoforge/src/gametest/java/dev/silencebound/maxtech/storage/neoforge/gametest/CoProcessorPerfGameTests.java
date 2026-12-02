package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * A tier-3 CPU with three elite co-processors (49 lanes) working a job of 48 leaf steps: every run sends one craft of
 * each leaf, 48 dispatches, within budget. Once every craft is out and all 48 lanes wait for outputs, a run allocates
 * no more than its fixed overhead, nothing per lane. Own batch.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CoProcessorPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAME = "perf_storage_cpu_co_processor_lanes";
    private static final int LEAVES = 48;
    private static final int RUNS = 50;
    /** Crafts per leaf: enough for the warm-up and two measured attempts, so every craft is out after them. */
    private static final int CRAFTS = 200;
    /** Mean time of one CPU run that sends one craft on each of 48 lanes. */
    private static final long BUDGET_NANOS = 500_000;
    /**
     * Mean bytes one run allocates while every lane waits for its outputs: the run's fixed records and job lookups (450
     * to 570 bytes measured, by JIT state), nothing per lane; one 16-byte object per lane would add 768.
     */
    private static final long WAITING_ALLOCATION_BYTES = 1024;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        StorageTests.function(NAME, StorageTestEnvironment.clearing(CoProcessorPerfGameTests::perf));
    }

    private CoProcessorPerfGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        // Lanes cost nothing here: the runs follow each other within one tick, faster than the controller refills.
        StorageTests.test(event,
                event.registerEnvironment(MaxtechStorage.id(NAME),
                        new StorageTestEnvironment("crafting.cpu.tier3.muPerLane", "0", false)),
                NAME, MaxtechStorage.id("empty_16x12x16"), 400);
    }

    private static void perf(GameTestHelper helper) {
        CoProcessorGameTests.Wide wide = CoProcessorGameTests.wide(LEAVES, CRAFTS);
        CraftingTestContent.Host host = CoProcessorGameTests.network(helper, wide.patterns());
        BlockPos core = NetworkGameTests.at(4);
        helper.setBlock(core, CpuContent.CORE_3.get());
        List<Block> parts = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            parts.add(CpuContent.STORAGE.get());
        }
        for (int i = 0; i < 3; i++) {
            parts.add(CpuContent.CO_PROCESSOR_ELITE.get());
        }
        CoProcessorGameTests.parts(helper, core, parts);
        long[] time = new long[1];
        helper.startSequence().thenWaitUntil(() -> CoProcessorGameTests.network(host))
                .thenWaitUntil(() -> helper.assertTrue(cpu(helper, core).stats().lanes() > LEAVES, "lanes for all"))
                .thenExecute(() -> {
                    NetworkState network = CoProcessorGameTests.network(host);
                    for (StoredKey<ItemKey> source : wide.sources()) {
                        NetworkGameTests.insert(network, source, CRAFTS);
                    }
                    CoProcessorGameTests.submit(network, wide);
                    CpuCoreBlockEntity cpu = cpu(helper, core);
                    time[0] = helper.getLevel().getGameTime();
                    // Warm-up: the job start and the first sends.
                    for (int i = 0; i < 20; i++) {
                        cpu.work(++time[0]);
                    }
                    PerfBudget.measureUnder(helper, NAME, BUDGET_NANOS, () -> {
                        helper.assertTrue(cpu.busy(), "running");
                        int before = host.pushed;
                        long total = 0;
                        for (int i = 0; i < RUNS; i++) {
                            long start = System.nanoTime();
                            cpu.work(++time[0]);
                            total += System.nanoTime() - start;
                        }
                        helper.assertValueEqual(host.pushed - before, RUNS * LEAVES, "one craft per lane per run");
                        long mean = total / RUNS;
                        LOGGER.info("{}: mean run with {} lanes sending {} ms (budget {} ms).", NAME, LEAVES,
                                mean / 1e6, BUDGET_NANOS / 1e6);
                        return mean;
                    }, mean -> "a run sending on " + LEAVES + " lanes took " + mean / 1e6 + " ms");
                    for (int i = 0; i < 2 * CRAFTS && host.pushed < LEAVES * CRAFTS; i++) {
                        cpu.work(++time[0]);
                    }
                    helper.assertValueEqual(host.pushed, LEAVES * CRAFTS, "every craft out");
                    for (int i = 0; i < 20; i++) {
                        cpu.work(++time[0]);
                    }
                    helper.assertTrue(cpu.busy(), "waiting for outputs");
                    com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory
                            .getThreadMXBean();
                    int before = host.pushed;
                    long allocated = threads.getCurrentThreadAllocatedBytes();
                    for (int i = 0; i < RUNS; i++) {
                        cpu.work(++time[0]);
                    }
                    long perRun = (threads.getCurrentThreadAllocatedBytes() - allocated) / RUNS;
                    LOGGER.info("{}: {} bytes per run while all {} lanes wait.", NAME, perRun, LEAVES);
                    helper.assertValueEqual(host.pushed, before, "nothing more to send");
                    helper.assertTrue(perRun <= WAITING_ALLOCATION_BYTES,
                            "a waiting run allocated " + perRun + " bytes");
                }).thenSucceed();
    }

    private static CpuCoreBlockEntity cpu(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, CpuCoreBlockEntity.class);
    }
}
