package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.recovery.RecoveryBin;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.provider.CraftingDeliveries;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * A cancelled job whose CPU holds a fluid storage has no room for: the fluid stays in the CPU, which stays busy, until
 * storage has room (on a fill event or the task's backoff alone, part of it as room opens, across a reload); the items
 * storage refuses drop as before; breaking the core puts the fluid in the controller's recovery bin. A partial job
 * holding such a fluid keeps its items too until storage takes the fluid. A powered controller at x = 1, a test storage
 * device at x = 2, a pattern host at x = 3 and a CPU core at x = 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CpuCancelFluidGameTests {
    private static final String[] NAMES = {"cpu_cancel_keeps_fluid", "cpu_break_bins_fluid", "cpu_cancel_backoff_retry",
            "cpu_cancel_partial_fit", "cpu_cancel_survives_reload", "cpu_partial_holds_fluid"};
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final StoredKey<ItemKey> DIRT = StorageKeys.of(ItemKey.of(Items.DIRT));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final StoredKey<ItemKey> COAL = StorageKeys.of(ItemKey.of(Items.COAL));
    private static final StoredKey<ItemKey> TORCH = StorageKeys.of(ItemKey.of(Items.TORCH));
    private static final CraftingPattern STICKS = new CraftingPattern(CraftingPattern.Kind.PROCESSING,
            List.of(in(PLANKS, 2)), List.of(new PatternOutput(STICK, 4, 1f)), Optional.empty(), Optional.empty());
    /** Four torches from coal, a stick and 100 mB of water. */
    private static final CraftingPattern WET_TORCHES = new CraftingPattern(CraftingPattern.Kind.PROCESSING,
            List.of(in(COAL, 1), in(STICK, 1), in(WATER, 100)), List.of(new PatternOutput(TORCH, 4, 1f)),
            Optional.empty(), Optional.empty());
    /** Four sticks from two planks and 250 mB of water, one craft per dispatch on a bare tier-1 core. */
    private static final CraftingPattern WET_STICKS = new CraftingPattern(CraftingPattern.Kind.PROCESSING,
            List.of(in(PLANKS, 2), in(WATER, 250)), List.of(new PatternOutput(STICK, 4, 1f)), Optional.empty(),
            Optional.empty());

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        register(NAMES[0], CpuCancelFluidGameTests::cancelKeepsFluid);
        register(NAMES[1], CpuCancelFluidGameTests::breakBinsFluid);
        register(NAMES[2], CpuCancelFluidGameTests::backoffRetry);
        register(NAMES[3], CpuCancelFluidGameTests::partialFit);
        register(NAMES[4], CpuCancelFluidGameTests::survivesReload);
        register(NAMES[5], CpuCancelFluidGameTests::partialHoldsFluid);
    }

    private CpuCancelFluidGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("cpu_cancel_fluid"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    @SuppressWarnings("deprecation") // the stack-key constructor keeps the test short
    private static PatternInput in(StoredKey<?> key, long amount) {
        return new PatternInput(new PatternIngredient.Exact(key), amount, Optional.empty(), false);
    }

    private static final class Setup {
        final BlockPos core;
        final CraftingTestContent.Host host;
        final BlockPos cpu;
        final TestStorage.TestDevice device;
        UUID job = new UUID(0, 0);
        int pushed;

        Setup(BlockPos core, CraftingTestContent.Host host, BlockPos cpu, TestStorage.TestDevice device) {
            this.core = core;
            this.device = device;
            this.host = host;
            this.cpu = cpu;
        }

        NetworkState network() {
            NetworkState network = host.network();
            if (network == null) {
                throw new GameTestAssertException("the pattern host is in no network");
            }
            return network;
        }
    }

    private static Setup setUp(GameTestHelper helper) {
        return setUp(helper, List.of(WET_STICKS));
    }

    private static Setup setUp(GameTestHelper helper, List<CraftingPattern> patterns) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        TestStorage.TestDevice device = NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BlockPos hostPos = NetworkGameTests.at(3);
        helper.setBlock(hostPos, CraftingTestContent.HOST.get());
        CraftingTestContent.Host host = GameTestHelpers.getBlockEntity(helper, hostPos, CraftingTestContent.Host.class);
        host.setPatterns(patterns);
        BlockPos cpu = NetworkGameTests.at(4);
        helper.setBlock(cpu, CpuContent.CORE_1.get());
        return new Setup(core, host, cpu, device);
    }

    private static CpuCoreBlockEntity cpu(GameTestHelper helper, Setup setup) {
        return GameTestHelpers.getBlockEntity(helper, setup.cpu, CpuCoreBlockEntity.class);
    }

    /** Thirty-two sticks queued; after the first craft storage is filled up with dirt and the job cancelled. */
    private static GameTestSequence startAndCancel(GameTestHelper helper, Setup setup) {
        return helper.startSequence().thenWaitUntil(setup::network).thenExecute(() -> {
            NetworkState network = setup.network();
            NetworkGameTests.insert(network, PLANKS, 16);
            NetworkGameTests.insert(network, WATER, 2000);
            CraftingPlanner.Result plan = CraftingPlanner.planNow(network, STICK, 32);
            setup.job = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(UUID.randomUUID())).job().orElseThrow().id();
        }).thenWaitUntil(() -> helper.assertTrue(setup.host.pushed >= 1, "a craft sent")).thenExecute(() -> {
            int pushed = setup.host.pushed;
            helper.assertTrue(pushed < 8, "crafts left in the CPU");
            setup.pushed = pushed;
            NetworkState network = setup.network();
            NetworkGameTests.insert(network, DIRT, TestStorage.DEVICE_CAPACITY);
            helper.assertTrue(JobQueue.cancel(helper.getLevel(), setup.job), "cancel taken");
            helper.assertValueEqual(dropped(helper, setup), 16L - 2L * pushed, "the refused planks dropped");
            JobRun run = JobQueue.progress(helper.getLevel(), setup.job);
            if (run == null || !run.cancelling()) {
                throw new GameTestAssertException("the job stays cancelling");
            }
            helper.assertValueEqual(run.buffer().getLong(WATER), 2000L - 250L * pushed, "the CPU keeps the water");
            helper.assertValueEqual(run.buffer().getLong(PLANKS), 0L, "no planks left in the CPU");
            CpuCoreBlockEntity cpu = cpu(helper, setup);
            helper.assertTrue(setup.job.equals(cpu.job()) && cpu.busy() && cpu.returning(), "the CPU stays busy");
        }).thenIdle(20).thenExecute(() -> helper.assertTrue(setup.job.equals(cpu(helper, setup).job()),
                "still busy while storage is full"));
    }

    private static long dropped(GameTestHelper helper, Setup setup) {
        long dropped = 0;
        for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(setup.cpu)).inflate(2))) {
            if (item.getItem().is(Items.OAK_PLANKS)) {
                dropped += item.getItem().getCount();
            }
        }
        return dropped;
    }

    /** Room in storage again: the CPU flushes the water and is free; nothing was lost. */
    private static void cancelKeepsFluid(GameTestHelper helper) {
        Setup setup = setUp(helper);
        startAndCancel(helper, setup).thenExecute(() -> {
            NetworkState network = setup.network();
            try (Transaction transaction = Transaction.openRoot()) {
                network.extract(DIRT, TestStorage.DEVICE_CAPACITY, transaction);
                transaction.commit();
            }
            // As a drive does when a cell stops being full.
            network.fullCellsChanged();
        }).thenWaitUntil(() -> {
            helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(setup.job) == null, "the job ended");
            CpuCoreBlockEntity cpu = cpu(helper, setup);
            helper.assertTrue(cpu.job() == null && !cpu.returning(), "the CPU is free");
            helper.assertValueEqual(setup.network().contents().amount(WATER), 2000L - 250L * setup.pushed,
                    "the water is back in storage");
        }).thenSucceed();
    }

    /** Breaking the core while it holds the water puts the water in the controller's recovery bin. */
    private static void breakBinsFluid(GameTestHelper helper) {
        Setup setup = setUp(helper);
        startAndCancel(helper, setup).thenExecute(() -> helper.destroyBlock(setup.cpu)).thenWaitUntil(() -> {
            helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(setup.job) == null, "the job ended");
            ControllerBlockEntity core = GameTestHelpers.getBlockEntity(helper, setup.core,
                    ControllerBlockEntity.class);
            long binned = 0;
            for (RecoveryBin.Row row : core.recovery().rows(helper.getLevel().getGameTime())) {
                if (row.key().equals(WATER)) {
                    binned += row.amount();
                }
            }
            helper.assertValueEqual(binned, 2000L - 250L * setup.pushed, "the water is in the recovery bin");
        }).thenSucceed();
    }

    private static long held(GameTestHelper helper, Setup setup) {
        JobRun run = JobQueue.progress(helper.getLevel(), setup.job);
        return run == null ? -1 : run.buffer().getLong(WATER);
    }

    private static void extractDirt(NetworkState network, long amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            network.extract(DIRT, amount, transaction);
            transaction.commit();
        }
    }

    private static void assertReturned(GameTestHelper helper, Setup setup) {
        helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(setup.job) == null, "the job ended");
        CpuCoreBlockEntity cpu = cpu(helper, setup);
        helper.assertTrue(cpu.job() == null && !cpu.returning(), "the CPU is free");
        helper.assertValueEqual(setup.network().contents().amount(WATER), 2000L - 250L * setup.pushed,
                "the water is back in storage");
    }

    /** Room again without any fill or network event: the task's backoff alone retries and the water goes back. */
    private static void backoffRetry(GameTestHelper helper) {
        Setup setup = setUp(helper);
        startAndCancel(helper, setup).thenExecute(() -> extractDirt(setup.network(), TestStorage.DEVICE_CAPACITY))
                .thenWaitUntil(() -> assertReturned(helper, setup)).thenSucceed();
    }

    /** Room for part of the water: that part goes back, the rest stays in the busy CPU; nothing is counted twice. */
    private static void partialFit(GameTestHelper helper) {
        Setup setup = setUp(helper);
        long[] before = new long[1];
        startAndCancel(helper, setup).thenExecute(() -> {
            before[0] = held(helper, setup);
            extractDirt(setup.network(), 500);
            setup.network().fullCellsChanged();
        }).thenWaitUntil(() -> {
            helper.assertValueEqual(setup.network().contents().amount(WATER), 500L, "the part that fits went back");
            helper.assertValueEqual(held(helper, setup), before[0] - 500, "the rest stays in the CPU");
        }).thenExecute(() -> {
            JobRun run = JobQueue.progress(helper.getLevel(), setup.job);
            helper.assertTrue(run != null && run.cancelling(), "still cancelling");
            helper.assertTrue(setup.job.equals(cpu(helper, setup).job()), "still busy");
            extractDirt(setup.network(), TestStorage.DEVICE_CAPACITY);
            setup.network().fullCellsChanged();
        }).thenWaitUntil(() -> assertReturned(helper, setup)).thenSucceed();
    }

    /**
     * The core unloads and loads again while it holds the water: right after the load it says it waits for room, it
     * stays busy, and it returns the water once storage has room.
     */
    private static void survivesReload(GameTestHelper helper) {
        Setup setup = setUp(helper);
        startAndCancel(helper, setup).thenExecute(() -> {
            CpuCoreBlockEntity old = cpu(helper, setup);
            CompoundTag saved = old.saveWithoutMetadata(helper.getLevel().registryAccess());
            old.onChunkUnloaded();
            CpuCoreBlockEntity copy = new CpuCoreBlockEntity(old.getBlockPos(), old.getBlockState());
            copy.loadWithComponents(saved, helper.getLevel().registryAccess());
            helper.getLevel().getChunkAt(old.getBlockPos()).addAndRegisterBlockEntity(copy);
            helper.assertTrue(copy.returning() && setup.job.equals(copy.job()),
                    "waiting for room right after the load");
        }).thenIdle(10).thenExecute(() -> {
            helper.assertTrue(cpu(helper, setup).returning(), "still waiting after its first run");
            helper.assertTrue(held(helper, setup) > 0, "the water stays held");
            extractDirt(setup.network(), TestStorage.DEVICE_CAPACITY);
            setup.network().fullCellsChanged();
        }).thenWaitUntil(() -> assertReturned(helper, setup)).thenSucceed();
    }

    /**
     * Torches without coal end partial while storage takes nothing: the job stays running and keeps both the water and
     * the stick the torches need (none drop; the three spare sticks went to storage as they arrived); once storage
     * takes things again it returns both and ends partial.
     */
    private static void partialHoldsFluid(GameTestHelper helper) {
        Setup setup = setUp(helper, List.of(STICKS, WET_TORCHES));
        helper.startSequence().thenWaitUntil(setup::network).thenExecute(() -> {
            NetworkState network = setup.network();
            NetworkGameTests.insert(network, PLANKS, 2);
            NetworkGameTests.insert(network, WATER, 100);
            CraftingPlanner.Result plan = CraftingPlanner.planNow(network, TORCH, 4);
            setup.job = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(UUID.randomUUID())).job().orElseThrow().id();
        }).thenWaitUntil(() -> helper.assertValueEqual(setup.host.pushed, 1, "the stick craft sent"))
                .thenExecute(() -> {
                    NetworkState network = setup.network();
                    NetworkGameTests.insert(network, STICK, 4);
                    CraftingDeliveries.delivered(network, STICK, 4);
                    setup.device.provider.refuseInserts = true;
                }).thenWaitUntil(() -> helper.assertTrue(cpu(helper, setup).returning(), "holding")).thenExecute(() -> {
                    NetworkState network = setup.network();
                    JobRun run = JobQueue.progress(helper.getLevel(), setup.job);
                    if (run == null) {
                        throw new GameTestAssertException("the job ended");
                    }
                    helper.assertValueEqual(run.buffer().getLong(WATER), 100L, "the water stays in the CPU");
                    helper.assertValueEqual(run.buffer().getLong(STICK), 1L, "the torch's stick stays in the CPU");
                    helper.assertValueEqual(network.contents().amount(STICK), 3L, "the spare sticks in storage");
                    helper.assertValueEqual(droppedSticks(helper, setup), 0L, "no sticks dropped");
                    CraftingJob job = CraftingJobs.get(helper.getLevel()).get(setup.job);
                    helper.assertTrue(job != null && job.state() == JobState.RUNNING, "still running");
                    setup.device.provider.refuseInserts = false;
                    setup.network().fullCellsChanged();
                }).thenWaitUntil(() -> {
                    CraftingJob job = CraftingJobs.get(helper.getLevel()).get(setup.job);
                    helper.assertTrue(job != null && job.state() == JobState.PARTIAL, "partial");
                    helper.assertValueEqual(setup.network().contents().amount(WATER), 100L, "the water is back");
                    helper.assertValueEqual(setup.network().contents().amount(STICK), 4L, "the sticks are back");
                    helper.assertValueEqual(droppedSticks(helper, setup), 0L, "no sticks dropped");
                    helper.assertTrue(!cpu(helper, setup).returning(), "the CPU is free");
                }).thenSucceed();
    }

    private static long droppedSticks(GameTestHelper helper, Setup setup) {
        long dropped = 0;
        for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(setup.cpu)).inflate(2))) {
            if (item.getItem().is(Items.STICK)) {
                dropped += item.getItem().getCount();
            }
        }
        return dropped;
    }
}
