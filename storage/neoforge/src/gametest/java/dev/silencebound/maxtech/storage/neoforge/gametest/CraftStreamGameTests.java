package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.provider.CraftingDeliveries;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Finished outputs go to network storage as each batch arrives, not when the job ends: the first batch of sticks is in
 * storage while the job still runs; sticks a later step of the same job needs stay in the CPU and only the rest goes
 * out; another kind streams the same way; a run saved while the CPU still held finished outputs loads and puts them
 * into storage when it ends; a cancel after a streamed batch loses nothing. Layout as in
 * {@link CraftingJobStoredKeyGameTests}: controller, storage device, pattern host, tier-1 CPU core along x.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CraftStreamGameTests {
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final StoredKey<ItemKey> LADDER = StorageKeys.of(ItemKey.of(Items.LADDER));
    private static final StoredKey<ItemKey> DIRT = StorageKeys.of(ItemKey.of(Items.DIRT));
    private static final StoredKey<Integer> PRODUCT = new StoredKey<>(ResourceTestContent.SIMULATING, 8);
    private static final CraftingPattern STICKS = processing(PLANKS, 2, STICK, 4);
    private static final CraftingPattern LADDERS = processing(STICK, 4, LADDER, 1);
    private static final CraftingPattern PRODUCTS = processing(DIRT, 1, PRODUCT, 100);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        ResourceTestContent.init();
        register("craft_stream_first_batch", CraftStreamGameTests::firstBatch);
        register("craft_stream_keeps_intermediate", CraftStreamGameTests::keepsIntermediate);
        register("craft_stream_other_kind", CraftStreamGameTests::otherKind);
        register("craft_stream_old_buffer_flushes", CraftStreamGameTests::oldBufferFlushes);
        register("craft_stream_cancel_keeps_all", CraftStreamGameTests::cancelKeepsAll);
    }

    private CraftStreamGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("craft_stream"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    // ---- helpers

    private static CraftingPattern processing(StoredKey<?> input, long amount, StoredKey<?> output, long made) {
        return new CraftingPattern(CraftingPattern.Kind.PROCESSING,
                List.of(new PatternInput(new PatternIngredient.Exact(input), amount, Optional.empty(), false)),
                List.of(new PatternOutput(output, made, 1f)), Optional.empty(), Optional.empty());
    }

    /** Powered controller at x 1, storage device at x 2, pattern host at x 3, tier-1 CPU core at x 4. */
    static CraftingTestContent.Host setUp(GameTestHelper helper, List<CraftingPattern> patterns) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(3), CraftingTestContent.HOST.get());
        CraftingTestContent.Host host = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3),
                CraftingTestContent.Host.class);
        host.setPatterns(patterns);
        helper.setBlock(NetworkGameTests.at(4), CpuContent.CORE_1.get());
        return host;
    }

    static NetworkState network(CraftingTestContent.Host host) {
        NetworkState network = host.network();
        if (network == null) {
            throw new GameTestAssertException("the pattern host is in no network");
        }
        return network;
    }

    private static UUID submit(NetworkState network, CraftingPlanner.Result plan) {
        JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID()));
        return submission.job().orElseThrow(() -> new GameTestAssertException("refused: " + submission.refusal())).id();
    }

    private static boolean gone(GameTestHelper helper, UUID id) {
        return CraftingJobs.get(helper.getLevel()).get(id) == null;
    }

    private static JobState state(GameTestHelper helper, UUID id) {
        CraftingJob job = CraftingJobs.get(helper.getLevel()).get(id);
        return job == null ? JobState.DONE : job.state();
    }

    /** What job {@code id} still waits for of {@code key} from its machines. */
    static long owed(NetworkState network, UUID id, StoredKey<?> key) {
        CraftingJob job = CraftingJobs.get(network.level()).get(id);
        JobRun run = CraftingRuns.get(network.level()).get(id);
        long out = 0;
        for (int i = 0; job != null && run != null && i < job.steps().size(); i++) {
            if (job.steps().get(i).key().equals(key)) {
                out += run.inflight(i);
            }
        }
        return out;
    }

    /** {@code amount} of {@code key} comes back the way a provider reports what it pulled out of a machine. */
    static void arrive(NetworkState network, StoredKey<?> key, long amount) {
        if (amount > 0) {
            NetworkGameTests.insert(network, key, amount);
            CraftingDeliveries.delivered(network, key, amount);
        }
    }

    // ---- tests

    /**
     * Sixteen sticks from eight planks: the first four sticks back are in storage at once while the job runs on; the
     * job ends with all sixteen stored and nothing held.
     */
    private static void firstBatch(GameTestHelper helper) {
        CraftingTestContent.Host host = setUp(helper, List.of(STICKS));
        UUID[] id = new UUID[1];
        boolean[] machine = new boolean[1];
        helper.onEachTick(() -> {
            if (machine[0]) {
                arrive(network(host), STICK, owed(network(host), id[0], STICK));
            }
        });
        helper.startSequence().thenWaitUntil(() -> network(host)).thenExecute(() -> {
            NetworkGameTests.insert(network(host), PLANKS, 8);
            id[0] = submit(network(host), CraftingPlanner.planNow(network(host), STICK, 16));
        }).thenWaitUntil(() -> helper.assertTrue(host.pushed >= 1, "a craft sent")).thenExecute(() -> {
            arrive(network(host), STICK, 4);
            helper.assertValueEqual(network(host).contents().amount(STICK), 4L, "the first batch in storage");
        }).thenIdle(5).thenExecute(() -> {
            helper.assertValueEqual(state(helper, id[0]), JobState.RUNNING, "the job still runs");
            helper.assertValueEqual(network(host).contents().amount(STICK), 4L, "the first batch stays in storage");
            JobRun run = Objects.requireNonNull(JobQueue.progress(helper.getLevel(), id[0]), "progress");
            helper.assertValueEqual(run.buffer().getLong(STICK), 0L, "the CPU holds no sticks");
            machine[0] = true;
        }).thenWaitUntil(() -> helper.assertTrue(gone(helper, id[0]), "the job finished")).thenExecute(() -> {
            helper.assertValueEqual(network(host).contents().amount(STICK), 16L, "sixteen sticks");
            helper.assertValueEqual(network(host).contents().amount(PLANKS), 0L, "every plank used");
        }).thenSucceed();
    }

    /**
     * One order for eight sticks and a ladder made of four more, on a CPU with a second lane so both stick steps go out
     * together: of the twelve sticks back, the four the ladder takes stay in the CPU and the eight asked for go to
     * storage at once. The ladder is sent and the job ends with eight sticks and the ladder stored.
     */
    private static void keepsIntermediate(GameTestHelper helper) {
        CraftingTestContent.Host host = setUp(helper, List.of(STICKS, LADDERS));
        helper.setBlock(NetworkGameTests.at(4).above(), CpuContent.LANE.get());
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> network(host)).thenIdle(5).thenExecute(() -> {
            NetworkGameTests.insert(network(host), PLANKS, 6);
            id[0] = submit(network(host), CraftingPlanner.planOrderNow(network(host),
                    List.of(new CraftingPlanner.Root(STICK, 8), new CraftingPlanner.Root(LADDER, 1))));
        }).thenWaitUntil(
                () -> helper.assertValueEqual(owed(network(host), id[0], STICK), 12L, "three stick crafts out"))
                .thenExecute(() -> {
                    arrive(network(host), STICK, 12);
                    helper.assertValueEqual(network(host).contents().amount(STICK), 8L,
                            "the sticks asked for in storage");
                    JobRun run = Objects.requireNonNull(JobQueue.progress(helper.getLevel(), id[0]), "progress");
                    helper.assertValueEqual(run.buffer().getLong(STICK), 4L, "the ladder's sticks in the CPU");
                })
                .thenWaitUntil(() -> helper.assertValueEqual(owed(network(host), id[0], LADDER), 1L, "the ladder sent"))
                .thenExecute(() -> {
                    helper.assertValueEqual(host.pushed, 4, "three stick crafts and the ladder");
                    arrive(network(host), LADDER, 1);
                }).thenWaitUntil(() -> helper.assertTrue(gone(helper, id[0]), "the job finished")).thenExecute(() -> {
                    helper.assertValueEqual(network(host).contents().amount(STICK), 8L, "eight sticks");
                    helper.assertValueEqual(network(host).contents().amount(LADDER), 1L, "the ladder");
                    helper.assertValueEqual(network(host).contents().amount(PLANKS), 0L, "every plank used");
                }).thenSucceed();
    }

    /** Four hundred of a test kind from dirt: the first hundred back are in storage while the job runs. */
    private static void otherKind(GameTestHelper helper) {
        CraftingTestContent.Host host = setUp(helper, List.of(PRODUCTS));
        UUID[] id = new UUID[1];
        boolean[] machine = new boolean[1];
        helper.onEachTick(() -> {
            if (machine[0]) {
                arrive(network(host), PRODUCT, owed(network(host), id[0], PRODUCT));
            }
        });
        helper.startSequence().thenWaitUntil(() -> network(host)).thenExecute(() -> {
            NetworkGameTests.insert(network(host), DIRT, 4);
            id[0] = submit(network(host), CraftingPlanner.planNow(network(host), PRODUCT, 400));
        }).thenWaitUntil(() -> helper.assertTrue(host.pushed >= 1, "a craft sent")).thenExecute(() -> {
            arrive(network(host), PRODUCT, 100);
        }).thenIdle(5).thenExecute(() -> {
            helper.assertValueEqual(state(helper, id[0]), JobState.RUNNING, "the job still runs");
            helper.assertValueEqual(network(host).contents().amount(PRODUCT), 100L, "the first batch in storage");
            machine[0] = true;
        }).thenWaitUntil(() -> helper.assertTrue(gone(helper, id[0]), "the job finished")).thenExecute(() -> {
            helper.assertValueEqual(network(host).contents().amount(PRODUCT), 400L, "all of it stored");
        }).thenSucceed();
    }

    /**
     * A run saved while its CPU held four finished sticks, as before outputs went to storage: it loads, the job
     * finishes, and those four go to storage with the rest, sixteen in all.
     */
    private static void oldBufferFlushes(GameTestHelper helper) {
        CraftingTestContent.Host host = setUp(helper, List.of(STICKS));
        UUID[] id = new UUID[1];
        boolean[] machine = new boolean[1];
        helper.onEachTick(() -> {
            if (machine[0]) {
                arrive(network(host), STICK, owed(network(host), id[0], STICK));
            }
        });
        helper.startSequence().thenWaitUntil(() -> network(host)).thenExecute(() -> {
            NetworkGameTests.insert(network(host), PLANKS, 8);
            id[0] = submit(network(host), CraftingPlanner.planNow(network(host), STICK, 16));
        }).thenWaitUntil(() -> helper.assertTrue(host.pushed >= 1, "a craft sent")).thenExecute(() -> {
            NetworkState network = network(host);
            arrive(network, STICK, 4);
            // The old executor took the counted sticks out of storage into the CPU.
            try (Transaction transaction = Transaction.openRoot()) {
                helper.assertValueEqual(network.extract(STICK, 4, transaction), 4L, "sticks taken back");
                transaction.commit();
            }
            RegistryOps<Tag> ops = CellGameTests.ops(helper);
            Tag saved = CraftingRuns.CODEC.encodeStart(ops, CraftingRuns.get(helper.getLevel())).getOrThrow();
            CompoundTag held = new CompoundTag();
            held.put("key", StorageKeys.CODEC.encodeStart(ops, STICK).getOrThrow());
            held.putLong("amount", 4);
            Tag job = UUIDUtil.CODEC.encodeStart(ops, id[0]).getOrThrow();
            helper.assertTrue(addToBuffer(saved, job, held), "the run's buffer found");
            CraftingRuns loaded = CraftingRuns.CODEC.parse(ops, saved).getOrThrow();
            JobRun run = Objects.requireNonNull(loaded.get(id[0]), "progress loaded");
            helper.assertValueEqual(run.buffer().getLong(STICK), 4L, "the CPU holds the four sticks");
            SavedDataType.set(helper.getLevel().getDataStorage(), CraftingRuns.TYPE, loaded);
            run.forgetNetworks();
            machine[0] = true;
        }).thenWaitUntil(() -> helper.assertTrue(gone(helper, id[0]), "the job finished")).thenExecute(() -> {
            helper.assertValueEqual(network(host).contents().amount(STICK), 16L, "sixteen sticks");
            helper.assertValueEqual(network(host).contents().amount(PLANKS), 0L, "every plank used");
        }).thenSucceed();
    }

    /** Adds {@code entry} to the saved buffer of the run of job {@code job} somewhere in {@code tag}. */
    private static boolean addToBuffer(Tag tag, Tag job, CompoundTag entry) {
        if (tag instanceof CompoundTag compound) {
            if (job.equals(compound.get("job")) && compound.get("buffer") instanceof ListTag buffer) {
                buffer.add(entry);
                return true;
            }
            for (String name : compound.getAllKeys()) {
                Tag value = compound.get(name);
                if (value != null && addToBuffer(value, job, entry)) {
                    return true;
                }
            }
        } else if (tag instanceof ListTag list) {
            for (Tag each : list) {
                if (addToBuffer(each, job, entry)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Cancelled after the first four sticks came back: those stay in storage, the planks of unsent crafts come back,
     * and sticks still out land in storage uncounted; nothing is lost or made twice.
     */
    private static void cancelKeepsAll(GameTestHelper helper) {
        CraftingTestContent.Host host = setUp(helper, List.of(STICKS));
        UUID[] id = new UUID[1];
        long[] out = new long[1];
        helper.startSequence().thenWaitUntil(() -> network(host)).thenExecute(() -> {
            NetworkGameTests.insert(network(host), PLANKS, 8);
            id[0] = submit(network(host), CraftingPlanner.planNow(network(host), STICK, 16));
        }).thenWaitUntil(() -> helper.assertTrue(host.pushed >= 1, "a craft sent")).thenExecute(() -> {
            NetworkState network = network(host);
            arrive(network, STICK, 4);
            out[0] = owed(network, id[0], STICK);
            helper.assertTrue(JobQueue.cancel(helper.getLevel(), id[0]), "cancelled");
            helper.assertTrue(gone(helper, id[0]), "job gone");
            int sent = host.pushed;
            helper.assertValueEqual(network.contents().amount(STICK), 4L, "the streamed sticks stay");
            helper.assertValueEqual(network.contents().amount(PLANKS), 8L - 2L * sent, "unsent planks back");
            arrive(network, STICK, out[0]);
            helper.assertValueEqual(network.contents().amount(STICK), 4L * sent, "every stick made is stored");
        }).thenSucceed();
    }
}
