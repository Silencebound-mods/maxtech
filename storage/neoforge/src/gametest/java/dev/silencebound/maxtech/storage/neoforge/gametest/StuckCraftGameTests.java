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
 * Why a craft is stuck (M7C item 9): a provider names a full machine, an output storage will not take, a machine
 * without FE and a network without power, and the job view's status lists the provider holding a running job up until
 * it is free again. A controller at x = 1, a test storage device at x = 2 (left out where storage must be missing) with
 * a CPU above it, the provider at x = 3 facing east and its machine at x = 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class StuckCraftGameTests {
    private static final String[] NAMES = {"stuck_machine_full_in_job_view", "stuck_output_blocked",
            "stuck_machine_without_energy"};
    private static final StoredKey<ItemKey> RAW_IRON = StorageKeys.of(ItemKey.of(Items.RAW_IRON));
    private static final StoredKey<ItemKey> COAL = StorageKeys.of(ItemKey.of(Items.COAL));
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], StuckCraftGameTests::machineFullInJobView);
        register(NAMES[1], StuckCraftGameTests::outputBlocked);
        register(NAMES[2], StuckCraftGameTests::machineWithoutEnergy);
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

    private static NetworkState network(InterfaceBlockEntity provider) {
        return BookCrafting.network(provider, Direction.EAST);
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

    /** Silicon in a lithograph without FE: once the provider looks for the output, it says there is no power. */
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
}
