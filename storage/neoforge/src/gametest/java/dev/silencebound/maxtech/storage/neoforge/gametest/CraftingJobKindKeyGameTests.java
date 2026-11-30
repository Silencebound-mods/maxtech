package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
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
import dev.silencebound.maxtech.storage.crafting.job.QueueBackgroundCrafting;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.plan.PlanTree;
import dev.silencebound.maxtech.storage.crafting.provider.CraftingDeliveries;
import dev.silencebound.maxtech.storage.crafting.stock.BackgroundCrafting;
import dev.silencebound.maxtech.storage.crafting.stock.BackgroundCrafts;
import dev.silencebound.maxtech.storage.crafting.stock.StockKeeperBlockEntity;
import dev.silencebound.maxtech.storage.crafting.stock.StockKeeperContent;
import dev.silencebound.maxtech.storage.crafting.stock.StockRule;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Crafting jobs, CPUs and stock keeping on Lib's kind keys (ADR-0017, KindKey part c2): a job and its progress saved
 * with stack keys mid-way load unchanged and finish; a cancel returns exactly what the CPU held, items and fluids;
 * stock keepers ask the same for item and fluid targets; energy and keys of a kind no mod registers are never
 * requested.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CraftingJobKindKeyGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final List<String> NAMES = new ArrayList<>();
    private static final String MISSING_KIND = "maxtech_missing:essence";
    private static final StackKey PLANKS = ItemKey.of(Items.OAK_PLANKS);
    private static final StackKey STICK = ItemKey.of(Items.STICK);
    private static final StackKey DIRT = ItemKey.of(Items.DIRT);
    private static final StackKey MUD = ItemKey.of(Items.MUD);
    private static final StackKey COBBLE = ItemKey.of(Items.COBBLESTONE);
    private static final StackKey WATER = FluidKey.of(Fluids.WATER);
    private static final CraftingPattern STICKS = new CraftingPattern(CraftingPattern.Kind.CRAFTING,
            List.of(in(PLANKS, 2)), List.of(new PatternOutput(StorageKeys.of(STICK), 4, 1f)), Optional.empty(),
            Optional.empty());
    private static final CraftingPattern MUDS = new CraftingPattern(CraftingPattern.Kind.PROCESSING,
            List.of(in(DIRT, 1), in(WATER, 250)), List.of(new PatternOutput(StorageKeys.of(MUD), 1, 1f)),
            Optional.empty(), Optional.empty());

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        BackgroundCrafts.install(StockKeepingGameTests.QUEUE);
        register("kindkey_job_old_format_finishes", CraftingJobKindKeyGameTests::oldFormatFinishes);
        register("kindkey_job_cancel_returns_exact", CraftingJobKindKeyGameTests::cancelReturnsExact);
        register("kindkey_job_energy_unknown_never_requested", CraftingJobKindKeyGameTests::neverRequested);
        register("kindkey_stock_items_and_fluids", CraftingJobKindKeyGameTests::stockItemsAndFluids);
    }

    private CraftingJobKindKeyGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("crafting_job_kindkey"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 400);
        }
    }

    // ---- helpers

    private static PatternInput in(StackKey key, long amount) {
        return new PatternInput(new PatternIngredient.Exact(StorageKeys.of(key)), amount, Optional.empty(), false);
    }

    private record Setup(CraftingTestContent.Host host, BlockPos cpu) {
    }

    /** Powered controller at x 1, storage device at x 2, pattern host at x 3, tier-1 CPU core at x 4. */
    private static Setup setUp(GameTestHelper helper, List<CraftingPattern> patterns) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(3), CraftingTestContent.HOST.get());
        CraftingTestContent.Host host = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3),
                CraftingTestContent.Host.class);
        host.setPatterns(patterns);
        helper.setBlock(NetworkGameTests.at(4), CpuContent.CORE_1.get());
        return new Setup(host, NetworkGameTests.at(4));
    }

    private static NetworkState network(Setup setup) {
        NetworkState network = setup.host().network();
        if (network == null) {
            throw new GameTestAssertException("the pattern host is in no network");
        }
        return network;
    }

    private static UUID submit(NetworkState network, StackKey key, long amount) {
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, key, amount);
        JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID()));
        return submission.job().orElseThrow(() -> new GameTestAssertException("refused: " + submission.refusal())).id();
    }

    private static boolean gone(GameTestHelper helper, UUID id) {
        return CraftingJobs.get(helper.getLevel()).get(id) == null;
    }

    private static KindKey<?> unknown(RegistryOps<Tag> ops) {
        CompoundTag tag = new CompoundTag();
        tag.putString(KindKey.KIND_FIELD, MISSING_KIND);
        tag.putString("id", "maxtech_missing:essence_of_gold");
        KindKey<?> key = KindKey.CODEC.parse(ops, tag).getOrThrow();
        if (!key.isUnknown()) {
            throw new GameTestAssertException("not an unknown resource: " + key);
        }
        return key;
    }

    private static KindKey<?> energy() {
        return new KindKey<>(ResourceKinds.ENERGY, EnergyKey.INSTANCE);
    }

    /** Offers every unit job {@code id} waits for back, the way a provider reports what it pulled out of a machine. */
    private static void machine(NetworkState network, UUID id, StackKey output) {
        CraftingJob job = CraftingJobs.get(network.level()).get(id);
        JobRun run = CraftingRuns.get(network.level()).get(id);
        long out = 0;
        for (int i = 0; job != null && run != null && i < job.steps().size(); i++) {
            out += run.inflight(i);
        }
        if (out > 0) {
            NetworkGameTests.insert(network, output, out);
            CraftingDeliveries.delivered(network, output, out);
        }
    }

    // ---- tests

    /**
     * Sixteen sticks from eight planks, stopped after the first craft went out: the level's jobs and runs are saved,
     * their keys written as the stack keys saved before kind keys, and loaded back in place of the live ones as a
     * restart would. The loaded job has kind keys and finishes: every plank used, sixteen sticks, nothing duplicated.
     */
    private static void oldFormatFinishes(GameTestHelper helper) {
        Setup setup = setUp(helper, List.of(STICKS));
        UUID[] id = new UUID[1];
        boolean[] machine = new boolean[1];
        helper.onEachTick(() -> {
            if (machine[0]) {
                machine(network(setup), id[0], STICK);
            }
        });
        helper.startSequence().thenWaitUntil(() -> network(setup)).thenExecute(() -> {
            NetworkGameTests.insert(network(setup), PLANKS, 8);
            id[0] = submit(network(setup), STICK, 16);
        }).thenWaitUntil(() -> helper.assertTrue(setup.host().pushed >= 1, "a craft sent")).thenExecute(() -> {
            RegistryOps<Tag> ops = CellGameTests.ops(helper);
            int[] converted = new int[1];
            Tag jobs = LogicKindKeyGameTests.oldFormat(ops,
                    CraftingJobs.CODEC.encodeStart(ops, CraftingJobs.get(helper.getLevel())).getOrThrow(), converted);
            Tag runs = LogicKindKeyGameTests.oldFormat(ops,
                    CraftingRuns.CODEC.encodeStart(ops, CraftingRuns.get(helper.getLevel())).getOrThrow(), converted);
            helper.assertTrue(converted[0] >= 3, "keys written in the old format: " + converted[0]);
            CraftingJobs loadedJobs = CraftingJobs.CODEC.parse(ops, jobs).getOrThrow();
            CraftingRuns loadedRuns = CraftingRuns.CODEC.parse(ops, runs).getOrThrow();
            CraftingJob job = Objects.requireNonNull(loadedJobs.get(id[0]), "job loaded");
            JobRun run = Objects.requireNonNull(loadedRuns.get(id[0]), "progress loaded");
            helper.assertValueEqual(job.key(), StorageKeys.of(STICK), "the job's key as a kind key");
            helper.assertValueEqual(job.steps().get(1).key(), StorageKeys.of(PLANKS), "a step's key as a kind key");
            long held = run.buffer().getLong(StorageKeys.of(PLANKS));
            helper.assertValueEqual(held + 2L * setup.host().pushed + network(setup).contents().amount(PLANKS), 8L,
                    "every plank held, sent or stored");
            Tag again = CraftingRuns.CODEC.encodeStart(ops, loadedRuns).getOrThrow();
            helper.assertTrue(again.toString().contains(ResourceKinds.ITEM.id().toString()), "saved back as kind keys");
            SavedDataType.set(helper.getLevel().getDataStorage(), CraftingJobs.TYPE, loadedJobs);
            SavedDataType.set(helper.getLevel().getDataStorage(), CraftingRuns.TYPE, loadedRuns);
            run.forgetNetworks();
            machine[0] = true;
        }).thenWaitUntil(() -> helper.assertTrue(gone(helper, id[0]), "the job finished")).thenExecute(() -> {
            NetworkState network = network(setup);
            helper.assertValueEqual(setup.host().pushed, 4, "four crafts, none sent twice");
            helper.assertValueEqual(network.contents().amount(PLANKS), 0L, "every plank used");
            helper.assertValueEqual(network.contents().amount(STICK), 16L, "sixteen sticks");
        }).thenSucceed();
    }

    /**
     * Eight mud from dirt and water: the CPU holds both kinds at the start, nothing more than the plan uses; a cancel
     * after the first crafts returns exactly what was not sent, items and millibuckets alike.
     */
    private static void cancelReturnsExact(GameTestHelper helper) {
        Setup setup = setUp(helper, List.of(MUDS));
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> network(setup)).thenExecute(() -> {
            NetworkState network = network(setup);
            NetworkGameTests.insert(network, DIRT, 10);
            NetworkGameTests.insert(network, WATER, 3000);
            id[0] = submit(network, MUD, 8);
        }).thenWaitUntil(() -> helper.assertTrue(setup.host().pushed >= 1, "a craft sent")).thenExecute(() -> {
            NetworkState network = network(setup);
            JobRun run = Objects.requireNonNull(JobQueue.progress(helper.getLevel(), id[0]), "progress kept");
            int sent = setup.host().pushed;
            Object2LongMap<KindKey<?>> held = run.buffer();
            helper.assertValueEqual(held.getLong(StorageKeys.of(DIRT)), 8L - sent, "dirt reserved for unsent crafts");
            helper.assertValueEqual(held.getLong(StorageKeys.of(WATER)), 250L * (8 - sent),
                    "water reserved for unsent crafts");
            helper.assertValueEqual(network.contents().amount(DIRT), 2L, "the spare dirt stays");
            helper.assertValueEqual(network.contents().amount(WATER), 1000L, "the spare water stays");
            helper.assertTrue(JobQueue.cancel(helper.getLevel(), id[0]), "cancelled");
            helper.assertValueEqual(network.contents().amount(DIRT), 10L - sent, "dirt back but what was sent");
            helper.assertValueEqual(network.contents().amount(WATER), 3000L - 250L * sent,
                    "water back but what was sent");
            helper.assertTrue(gone(helper, id[0]), "job gone");
        }).thenSucceed();
    }

    /**
     * Energy and an unknown resource are never planned, queued or requested: the planner answers a failed plan, the job
     * queue refuses it, background crafting refuses it, and a stock rule for either is never active. An old stack key
     * stock rule loads as its kind key; a rule with an unknown kind saves back unchanged.
     */
    private static void neverRequested(GameTestHelper helper) {
        Setup setup = setUp(helper, List.of(STICKS));
        helper.startSequence().thenWaitUntil(() -> network(setup)).thenExecute(() -> {
            NetworkState network = network(setup);
            RegistryOps<Tag> ops = CellGameTests.ops(helper);
            for (KindKey<?> key : List.of(energy(), unknown(ops))) {
                CraftingPlanner.Result plan = CraftingPlanner.planNow(network, key, 4);
                helper.assertTrue(plan.plan().failure().equals(Optional.of(PlanTree.Failure.ERROR)),
                        key.kindId() + " is not planned");
                helper.assertTrue(plan.plan().steps().isEmpty(), key.kindId() + " has no steps");
                JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                        JobQueue.Request.player(UUID.randomUUID()));
                helper.assertTrue(submission.job().isEmpty(), key.kindId() + " gets no job");
                helper.assertTrue(!QueueBackgroundCrafting.INSTANCE.submit(network,
                        new BackgroundCrafting.Request(key, 4, 0, 0, OwnerRecord.UNOWNED), outcome -> {
                        }), key.kindId() + " refused as a background request");
                StockRule rule = StockRule.EMPTY.withKey(Optional.of(key)).withKeep(64);
                helper.assertTrue(!rule.active(), key.kindId() + " rule never active");
            }
            for (CraftingJob job : CraftingJobs.get(helper.getLevel()).all()) {
                helper.assertTrue(StorageKeys.movable(job.key()), "no job for " + job.key());
            }

            CompoundTag old = new CompoundTag();
            CompoundTag oldKey = new CompoundTag();
            oldKey.putString("kind", "item");
            oldKey.putString("id", "minecraft:cobblestone");
            old.put("key", oldKey);
            old.putLong("keep", 64);
            helper.assertValueEqual(StockRule.CODEC.parse(NbtOps.INSTANCE, old).getOrThrow(),
                    StockRule.EMPTY.withKey(COBBLE).withKeep(64).withRestart(0), "an old rule loads as its kind key");

            StockRule kept = StockRule.EMPTY.withKey(Optional.of(unknown(ops))).withKeep(64);
            Tag saved = StockRule.CODEC.encodeStart(ops, kept).getOrThrow();
            StockRule loaded = StockRule.CODEC.parse(ops, saved).getOrThrow();
            helper.assertTrue(loaded.key().isPresent() && loaded.key().get().isUnknown(), "the unknown key kept");
            helper.assertValueEqual(StockRule.CODEC.encodeStart(ops, loaded).getOrThrow(), saved,
                    "saved back unchanged");
        }).thenSucceed();
    }

    /**
     * One keeper with four rules: cobblestone and water (in mB) each keep 100 from 50 in batches of 32; energy and an
     * unknown resource keep 100 too. The keeper asks for 32 cobblestone and 32 mB of water and never for the others.
     */
    private static void stockItemsAndFluids(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(3), StockKeeperContent.KEEPER.get());
        NetworkGameTests.power(helper, controller, 1_000_000);
        StockKeeperBlockEntity keeper = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3),
                StockKeeperBlockEntity.class);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(keeper.network() != null, "networked"))
                .thenExecute(() -> {
                    NetworkState network = (NetworkState) keeper.network();
                    RegistryOps<Tag> ops = CellGameTests.ops(helper);
                    NetworkGameTests.insert(network, COBBLE, 50);
                    NetworkGameTests.insert(network, WATER, 50);
                    keeper.worker().setRule(0, rule(StorageKeys.of(COBBLE)));
                    keeper.worker().setRule(1, rule(StorageKeys.of(WATER)));
                    keeper.worker().setRule(2, rule(energy()));
                    keeper.worker().setRule(3, rule(unknown(ops)));
                }).thenWaitUntil(() -> helper.assertValueEqual(calls(keeper).size(), 2, "two requests")).thenIdle(20)
                .thenExecute(() -> {
                    List<StockKeepingGameTests.Call> calls = calls(keeper);
                    helper.assertValueEqual(calls.size(), 2, "still two requests");
                    List<KindKey<?>> keys = new ArrayList<>();
                    for (StockKeepingGameTests.Call call : calls) {
                        keys.add(call.request().key());
                        helper.assertValueEqual(call.request().amount(), 32L, call.request().key() + " amount");
                    }
                    helper.assertTrue(keys.contains(StorageKeys.of(COBBLE)) && keys.contains(StorageKeys.of(WATER)),
                            "cobblestone and water asked for: " + keys);
                    helper.assertTrue(keeper.worker().rule(3).key().orElseThrow().isUnknown(), "unknown rule kept");
                }).thenSucceed();
    }

    private static StockRule rule(KindKey<?> key) {
        return StockRule.EMPTY.withKey(Optional.of(key)).withKeep(100).withRestart(100).withBatch(32);
    }

    private static List<StockKeepingGameTests.Call> calls(StockKeeperBlockEntity keeper) {
        NetworkState network = (NetworkState) keeper.network();
        return network == null ? List.of() : StockKeepingGameTests.QUEUE.calls(network);
    }
}
