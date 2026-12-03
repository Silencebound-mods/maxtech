package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.worker.MachineWorker;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.job.LostBatches;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.machine.MachineContent;
import dev.silencebound.maxtech.storage.machine.MachineKind;
import dev.silencebound.maxtech.storage.material.MaterialContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Why a craft is stuck (M7C item 9): a worker names a full machine, an output storage will not take and a machine
 * without FE, and the job view's status lists the worker holding a running job up until it is free again; it names
 * inputs storage no longer has, and a job whose step has no recipe ends instead of waiting. A controller at x = 1, a
 * test storage device at x = 2 (left out where storage must be missing) with a CPU above it and a library below it, the
 * interface at x = 3 facing east and its machine at x = 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class StuckCraftGameTests {
    private static final String[] NAMES = {"stuck_machine_full_in_job_view", "stuck_output_blocked",
            "stuck_machine_without_energy", "stuck_job_without_recipe", "stuck_missing_inputs"};
    private static final StoredKey<ItemKey> RAW_IRON = StorageKeys.of(ItemKey.of(Items.RAW_IRON));
    private static final StoredKey<ItemKey> COAL = StorageKeys.of(ItemKey.of(Items.COAL));
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], StuckCraftGameTests::machineFullInJobView);
        register(NAMES[1], StuckCraftGameTests::outputBlocked);
        register(NAMES[2], StuckCraftGameTests::machineWithoutEnergy);
        register(NAMES[3], StuckCraftGameTests::jobWithoutRecipe);
        register(NAMES[4], StuckCraftGameTests::missingInputs);
    }

    private StuckCraftGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("stuck"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 300);
        }
    }

    private static PatternInput in(StoredKey<?> key) {
        return new PatternInput(new PatternIngredient.Exact(key), 1, Optional.empty(), false);
    }

    private static CraftingPattern processing(List<PatternInput> inputs, StoredKey<?> output) {
        return new CraftingPattern(CraftingPattern.Kind.PROCESSING, inputs, List.of(new PatternOutput(output, 1, 1f)),
                Optional.empty(), Optional.empty());
    }

    /** Controller (powered when {@code fe} > 0), storage unless {@code storage} is false, and the interface. */
    private static InterfaceBlockEntity setUp(GameTestHelper helper, long fe, boolean storage) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        if (fe > 0) {
            NetworkGameTests.power(helper, core, fe);
        }
        if (storage) {
            NetworkGameTests.device(helper, NetworkGameTests.at(2));
        } else {
            NetworkGameTests.cables(helper, 2, 2, CableContent.STORAGE_CABLE_TIER_1.type().get());
        }
        return BookCrafting.iface(helper, NetworkGameTests.at(3));
    }

    private static NetworkState network(InterfaceBlockEntity iface) {
        return BookCrafting.network(iface, Direction.EAST);
    }

    /** The interface's worker for the machine at {@code NetworkGameTests.at(4)}; throws until it is registered. */
    private static MachineWorker worker(InterfaceBlockEntity iface) {
        return BookCrafting.worker(iface, Direction.EAST);
    }

    /** The book recipe {@code pattern} becomes for the machine at {@code NetworkGameTests.at(4)}. */
    private static Recipe recipe(GameTestHelper helper, CraftingPattern pattern) {
        return BookCrafting.machineRecipe(pattern, helper.getBlockState(NetworkGameTests.at(4)).getBlock());
    }

    /**
     * Hands {@code crafts} crafts of {@code pattern} to the network's workers of the machine at
     * {@code NetworkGameTests.at(4)}.
     */
    private static int dispatch(GameTestHelper helper, NetworkState network, CraftingPattern pattern, int crafts,
            Object2LongMap<StoredKey<?>> inputs) {
        return BookCrafting.dispatch(network, pattern, helper.getBlockState(NetworkGameTests.at(4)).getBlock(), crafts,
                inputs);
    }
    private static Object2LongOpenHashMap<StoredKey<?>> inputs(StoredKey<?> key, long amount) {
        Object2LongOpenHashMap<StoredKey<?>> map = new Object2LongOpenHashMap<>();
        map.put(key, amount);
        return map;
    }

    /**
     * A chest full of stone takes no raw iron: the interface says the machine is full, and the job, held since nothing
     * could be sent, names the worker and the reason in its status; once the chest has room the batch goes and the line
     * is gone.
     */
    private static void machineFullInJobView(GameTestHelper helper) {
        helper.setBlock(NetworkGameTests.at(4), Blocks.CHEST);
        ChestBlockEntity chest = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4), ChestBlockEntity.class);
        for (int i = 0; i < chest.getContainerSize(); i++) {
            chest.setItem(i, new ItemStack(Items.STONE, 64));
        }
        CraftingPattern pattern = processing(List.of(in(RAW_IRON)), IRON);
        InterfaceBlockEntity provider = setUp(helper, 1_000_000, true);
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        BlockPos library = NetworkGameTests.at(2).below();
        BookCrafting.library(helper, library);
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> {
            network(provider);
            BookCrafting.book(helper, library, List.of(recipe(helper, pattern)));
        }).thenExecute(() -> {
            NetworkState network = network(provider);
            NetworkGameTests.insert(network, RAW_IRON, 1);
            CraftingPlanner.Result plan = CraftingPlanner.planNow(network, IRON, 1);
            id[0] = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(UUID.randomUUID())).job().orElseThrow().id();
        }).thenWaitUntil(() -> {
            NetworkState network = network(provider);
            CraftingJob job = Objects.requireNonNull(CraftingJobs.get(helper.getLevel()).get(id[0]));
            JobRun run = JobQueue.progress(helper.getLevel(), id[0]);
            List<RequestPayloads.Stuck> stuck = CraftingSession.stuck(network, job, run);
            helper.assertValueEqual(stuck.size(), 1, "one stuck worker");
            helper.assertValueEqual(stuck.getFirst().reason(), StuckReason.MACHINE_FULL, "the machine is full");
            helper.assertValueEqual(stuck.getFirst().pos(), helper.absolutePos(NetworkGameTests.at(4)),
                    "where: the machine");
            helper.assertValueEqual(stuck.getFirst().key(), IRON, "the held-up step");
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess());
            RequestPayloads.JobStatus status = new RequestPayloads.JobStatus(1, id[0], List.of(), stuck);
            RequestPayloads.JobStatus.CODEC.encode(buffer, status);
            helper.assertValueEqual(RequestPayloads.JobStatus.CODEC.decode(buffer), status, "status codec");
        }).thenExecute(() -> {
            // Nothing could be sent: the job waits for its worker (held, not partial); with room in the chest the
            // worker's next look frees it and the batch goes.
            helper.assertValueEqual(Objects.requireNonNull(CraftingJobs.get(helper.getLevel()).get(id[0])).state(),
                    JobState.RUNNING, "held, still running");
            chest.setItem(0, ItemStack.EMPTY);
        }).thenWaitUntil(() -> {
            NetworkState network = network(provider);
            helper.assertTrue(chest.getItem(0).is(Items.RAW_IRON), "the batch went in");
            CraftingJob job = Objects.requireNonNull(CraftingJobs.get(helper.getLevel()).get(id[0]));
            helper.assertTrue(
                    CraftingSession.stuck(network, job, JobQueue.progress(helper.getLevel(), id[0])).isEmpty(),
                    "nothing stuck once it has room");
        }).thenExecute(() -> JobQueue.cancel(helper.getLevel(), id[0])).thenSucceed();
    }

    /** Smelted iron in the furnace with no storage on the network: the output is blocked. */
    private static void outputBlocked(GameTestHelper helper) {
        helper.setBlock(NetworkGameTests.at(4), Blocks.FURNACE);
        CraftingPattern pattern = processing(List.of(in(RAW_IRON), in(COAL)), IRON);
        InterfaceBlockEntity provider = setUp(helper, 1_000_000, false);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            Object2LongOpenHashMap<StoredKey<?>> given = inputs(RAW_IRON, 1);
            given.put(COAL, 1);
            helper.assertValueEqual(dispatch(helper, network(provider), pattern, 1, given), 1, "one craft in");
            FurnaceBlockEntity furnace = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4),
                    FurnaceBlockEntity.class);
            furnace.setItem(2, new ItemStack(Items.IRON_INGOT));
        }).thenWaitUntil(() -> helper.assertTrue(worker(provider).stuck() == StuckReason.OUTPUT_BLOCKED,
                "the output is blocked" + ": " + worker(provider).stuck())).thenSucceed();
    }

    /** Silicon in a lithograph without FE: once the worker looks for the output, it says there is no power. */
    private static void machineWithoutEnergy(GameTestHelper helper) {
        helper.setBlock(NetworkGameTests.at(4), MachineContent.block(MachineKind.LITHOGRAPH));
        StoredKey<ItemKey> silicon = StorageKeys.of(ItemKey.of(MaterialContent.SILICON.get()));
        CraftingPattern pattern = processing(List.of(in(silicon)), StorageKeys.of(ItemKey.of(Items.STONE)));
        InterfaceBlockEntity provider = setUp(helper, 1_000_000, true);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertTrue(worker(provider).stuck() == null,
                    "nothing stuck before" + ": " + worker(provider).stuck());
            helper.assertValueEqual(dispatch(helper, network(provider), pattern, 1, inputs(silicon, 1)), 1,
                    "one craft in");
        }).thenWaitUntil(() -> helper.assertTrue(worker(provider).stuck() == StuckReason.NO_POWER,
                "the machine has no power" + ": " + worker(provider).stuck())).thenSucceed();
    }

    /** For a job: an empty chest as the machine, the powered network with storage, a CPU and a library. */
    private static InterfaceBlockEntity jobSetUp(GameTestHelper helper) {
        helper.setBlock(NetworkGameTests.at(4), Blocks.CHEST);
        InterfaceBlockEntity iface = setUp(helper, 1_000_000, true);
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        BookCrafting.library(helper, NetworkGameTests.at(2).below());
        return iface;
    }

    /** Puts one raw iron into storage and submits a job for one ingot from it. */
    private static UUID submit(NetworkState network) {
        NetworkGameTests.insert(network, RAW_IRON, 1);
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, IRON, 1);
        return JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID())).job().orElseThrow().id();
    }

    /**
     * A job whose step has no recipe (as a job saved while pattern providers ran it loads) has nowhere to send it: the
     * job ends cancelled and the raw iron it took comes back to storage, instead of waiting in the CPU for ever.
     */
    private static void jobWithoutRecipe(GameTestHelper helper) {
        CraftingPattern pattern = processing(List.of(in(RAW_IRON)), IRON);
        InterfaceBlockEntity iface = jobSetUp(helper);
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> {
            network(iface);
            BookCrafting.book(helper, NetworkGameTests.at(2).below(), List.of(recipe(helper, pattern)));
        }).thenExecute(() -> {
            id[0] = submit(network(iface));
            CraftingJobs jobs = CraftingJobs.get(helper.getLevel());
            CraftingJob job = Objects.requireNonNull(jobs.get(id[0]));
            helper.assertTrue(job.recipeOf(job.steps().getFirst().pattern()) != null, "planned from the book");
            jobs.put(new CraftingJob(job.id(), job.requester(), job.key(), job.amount(), job.steps(), job.patterns(),
                    job.state(), job.created(), job.more(), List.of()));
        }).thenWaitUntil(
                () -> helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(id[0]) == null, "the job ended"))
                .thenExecute(() -> {
                    helper.assertValueEqual(network(iface).contents().amount(RAW_IRON), 1L,
                            "the raw iron is back in storage");
                    ChestBlockEntity chest = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4),
                            ChestBlockEntity.class);
                    helper.assertTrue(chest.isEmpty(), "nothing was sent");
                }).thenSucceed();
    }

    /**
     * A batch lost after storage ran out of its inputs: the job waits to take the raw iron again and its view names the
     * step as stuck on missing inputs; once storage has raw iron the line is gone.
     */
    private static void missingInputs(GameTestHelper helper) {
        CraftingPattern pattern = processing(List.of(in(RAW_IRON)), IRON);
        InterfaceBlockEntity iface = jobSetUp(helper);
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> {
            network(iface);
            BookCrafting.book(helper, NetworkGameTests.at(2).below(), List.of(recipe(helper, pattern)));
        }).thenExecute(() -> id[0] = submit(network(iface)))
                .thenWaitUntil(() -> helper.assertValueEqual(
                        Objects.requireNonNull(JobQueue.progress(helper.getLevel(), id[0])).sent(0), 1L,
                        "the batch went"))
                .thenExecute(() -> {
                    NetworkState network = network(iface);
                    CraftingJob job = Objects.requireNonNull(CraftingJobs.get(helper.getLevel()).get(id[0]));
                    JobRun run = Objects.requireNonNull(JobQueue.progress(helper.getLevel(), id[0]));
                    helper.assertTrue(CraftingSession.stuck(network, job, run).isEmpty(), "nothing stuck yet");
                    LostBatches.lost(helper.getLevel(), id[0], 0, 1);
                    helper.assertValueEqual(run.pull().getLong(RAW_IRON), 1L, "the job takes the raw iron again");
                    List<RequestPayloads.Stuck> stuck = CraftingSession.stuck(network, job, run);
                    helper.assertValueEqual(stuck.size(), 1, "one stuck line");
                    helper.assertValueEqual(stuck.getFirst().reason(), StuckReason.MISSING_INPUTS, "missing inputs");
                    helper.assertValueEqual(stuck.getFirst().key(), IRON, "the waiting step");
                    helper.assertValueEqual(job.state(), JobState.RUNNING, "the job waits");
                    NetworkGameTests.insert(network, RAW_IRON, 1);
                    helper.assertTrue(CraftingSession.stuck(network, job, run).isEmpty(),
                            "storage has raw iron again: no line");
                }).thenExecute(() -> JobQueue.cancel(helper.getLevel(), id[0])).thenSucceed();
    }
}
