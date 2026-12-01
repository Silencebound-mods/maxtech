package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuPart;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuStats;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuTier;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.research.Research;
import dev.silencebound.maxtech.storage.research.ResearchTeam;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * CPU co-processors: lanes per tier and summed over several blocks past the tier's lane cap, the co-processor cap, the
 * configured numbers, the research gate on advanced and elite ones, and a job whose many leaf steps run in parallel
 * without ever handing over more inputs than the job took. A powered controller at x = 1, a test storage device at x =
 * 2, a pattern host at x = 3 and a CPU core at x = 4; its parts run south from it.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CoProcessorGameTests {
    private static final String LANES = "cpu_co_processor_lanes";
    private static final String CONFIG = "cpu_co_processor_config";
    private static final String RESEARCH = "cpu_co_processor_research";
    private static final String PARALLEL = "cpu_co_processor_parallel_inputs";

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        register(LANES, CoProcessorGameTests::lanes);
        register(CONFIG, CoProcessorGameTests::config);
        register(RESEARCH, CoProcessorGameTests::research);
        register(PARALLEL, CoProcessorGameTests::parallelInputs);
    }

    private CoProcessorGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("cpu_co_processor"), StorageTestEnvironment.plain());
        for (String name : List.of(LANES, RESEARCH, PARALLEL)) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
        StorageTests.test(event,
                event.registerEnvironment(MaxtechStorage.id(CONFIG),
                        new StorageTestEnvironment(
                                "crafting.cpu.coProcessor.basicLanes;crafting.cpu.coProcessor.advancedLanes;"
                                        + "crafting.cpu.coProcessor.eliteLanes;crafting.cpu.coProcessor.maxLanes",
                                "2;3;5;9", false)),
                CONFIG, MaxtechStorage.id("empty_16x12x16"), 200);
    }

    private static CpuCoreBlockEntity cpu(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, CpuCoreBlockEntity.class);
    }

    /** The tier-1 lanes with {@code laneBlocks} lane blocks, worked out here from the config. */
    private static int tierLanes(int laneBlocks) {
        return Math.min(CpuStats.Caps.of(CpuTier.TIER_1).maxLanes(), 1 + laneBlocks);
    }

    /**
     * Co-processors add their lanes past the tier's lane cap, each tier its own number, summed over every block and
     * held by the co-processor cap.
     */
    private static void lanes(GameTestHelper helper) {
        BlockPos core = new BlockPos(5, 2, 5);
        helper.setBlock(core, CpuContent.CORE_1.get());
        int basic = StorageServerConfig.CPU_CO_BASIC_LANES.getAsInt();
        int advanced = StorageServerConfig.CPU_CO_ADVANCED_LANES.getAsInt();
        int elite = StorageServerConfig.CPU_CO_ELITE_LANES.getAsInt();
        int max = StorageServerConfig.CPU_CO_MAX_LANES.getAsInt();
        helper.startSequence().thenExecute(() -> {
            // Three lane blocks: past the tier-1 cap already, so only co-processors add lanes.
            helper.setBlock(core.north(), CpuContent.LANE.get());
            helper.setBlock(core.north(2), CpuContent.LANE.get());
            helper.setBlock(core.north(3), CpuContent.LANE.get());
            helper.setBlock(core.east(), CpuContent.CO_PROCESSOR_BASIC.get());
        }).thenWaitUntil(() -> {
            helper.assertValueEqual(cpu(helper, core).stats().coLanes(), basic, "a basic co-processor");
            helper.assertValueEqual(cpu(helper, core).stats().lanes(), tierLanes(3) + basic, "past the tier cap");
        }).thenExecute(() -> helper.setBlock(core.east(2), CpuContent.CO_PROCESSOR_ADVANCED.get())).thenWaitUntil(
                () -> helper.assertValueEqual(cpu(helper, core).stats().coLanes(), basic + advanced, "and an advanced"))
                .thenExecute(() -> {
                    helper.setBlock(core.south(), CpuContent.CO_PROCESSOR_ELITE.get());
                    helper.setBlock(core.south(2), CpuContent.CO_PROCESSOR_ELITE.get());
                })
                .thenWaitUntil(() -> helper.assertValueEqual(cpu(helper, core).stats().lanes(),
                        tierLanes(3) + Math.min(max, basic + advanced + 2 * elite), "summed over every block"))
                .thenExecute(() -> {
                    for (int i = 3; i <= 6; i++) {
                        helper.setBlock(core.south(i), CpuContent.CO_PROCESSOR_ELITE.get());
                    }
                })
                .thenWaitUntil(() -> helper.assertValueEqual(cpu(helper, core).stats().coLanes(),
                        Math.min(max, basic + advanced + 6 * elite), "held by the co-processor cap"))
                .thenExecute(() -> helper.destroyBlock(core.east()))
                .thenWaitUntil(() -> helper.assertValueEqual(cpu(helper, core).stats().coLanes(),
                        Math.min(max, advanced + 6 * elite), "a broken co-processor takes its lanes"))
                .thenSucceed();
    }

    /** The lanes per tier and the cap come from the config (2, 3, 5 and 9 in this batch). */
    private static void config(GameTestHelper helper) {
        BlockPos core = new BlockPos(5, 2, 5);
        helper.setBlock(core, CpuContent.CORE_1.get());
        helper.setBlock(core.east(), CpuContent.CO_PROCESSOR_BASIC.get());
        helper.setBlock(core.west(), CpuContent.CO_PROCESSOR_ADVANCED.get());
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(cpu(helper, core).stats().coLanes(), 2 + 3,
                        "configured basic and advanced lanes"))
                .thenExecute(() -> helper.setBlock(core.north(), CpuContent.CO_PROCESSOR_ELITE.get()))
                .thenWaitUntil(() -> {
                    helper.assertValueEqual(cpu(helper, core).stats().coLanes(), 9, "the configured cap of 9");
                    helper.assertValueEqual(cpu(helper, core).stats().lanes(), tierLanes(0) + 9, "lanes");
                }).thenSucceed();
    }

    /**
     * An owned CPU counts basic co-processors at once, advanced ones only after its owner's team researched them and
     * elite ones after their own node.
     */
    private static void research(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "co_processor_locked");
        ResearchTeam team = Research.team(player, true);
        MinecraftServer server = helper.getLevel().getServer();
        BlockPos core = new BlockPos(5, 2, 5);
        helper.setBlock(core, CpuContent.CORE_1.get());
        cpu(helper, core).setOwner(OwnerRecord.of(player));
        helper.setBlock(core.east(), CpuContent.CO_PROCESSOR_BASIC.get());
        helper.setBlock(core.west(), CpuContent.CO_PROCESSOR_ADVANCED.get());
        helper.setBlock(core.north(), CpuContent.CO_PROCESSOR_ELITE.get());
        int basic = StorageServerConfig.CPU_CO_BASIC_LANES.getAsInt();
        int advanced = StorageServerConfig.CPU_CO_ADVANCED_LANES.getAsInt();
        int elite = StorageServerConfig.CPU_CO_ELITE_LANES.getAsInt();
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(cpu(helper, core).count(CpuPart.CO_PROCESSOR_ELITE), 1,
                    "the elite one is in the cluster");
            helper.assertValueEqual(cpu(helper, core).stats().coLanes(), basic, "only the basic one counts");
        }).thenExecute(() -> {
            Research.addPoints(server, team, 1_000_000);
            spend(helper, server, team, "family_masks", "advanced_doping", "elite_processors", "co_processor_advanced");
            helper.assertValueEqual(cpu(helper, core).stats().coLanes(), basic + advanced, "advanced researched");
            spend(helper, server, team, "void_crystal", "co_processor_elite");
            helper.assertValueEqual(cpu(helper, core).stats().coLanes(), basic + advanced + elite, "elite researched");
        }).thenSucceed();
    }

    private static void spend(GameTestHelper helper, MinecraftServer server, ResearchTeam team, String... nodes) {
        for (String node : nodes) {
            helper.assertValueEqual(Research.spendPoints(server, team, MaxtechStorage.id(node)), Research.Result.DONE,
                    "researching " + node);
        }
    }

    /** A job of {@code leaves} leaf steps for one top craft; see {@link #wide}. */
    record Wide(List<CraftingPattern> patterns, List<KindKey<ItemKey>> sources, KindKey<ItemKey> top) {
    }

    /**
     * {@code leaves} processing patterns that each turn one source item into one part, and a top pattern that takes
     * {@code perTop} of every part: a job for one top item has a leaf step of {@code perTop} crafts per part, all
     * runnable at once. Items are taken from the registry in order, so the keys are distinct.
     */
    static Wide wide(int leaves, long perTop) {
        List<Item> items = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (!item.equals(Items.AIR) && items.size() < 2 * leaves + 1) {
                items.add(item);
            }
        }
        List<CraftingPattern> patterns = new ArrayList<>();
        List<KindKey<ItemKey>> sources = new ArrayList<>();
        List<PatternInput> topInputs = new ArrayList<>();
        for (int i = 0; i < leaves; i++) {
            KindKey<ItemKey> source = key(items.get(2 * i));
            KindKey<ItemKey> part = key(items.get(2 * i + 1));
            sources.add(source);
            patterns.add(processing(List.of(in(source, 1)), part));
            topInputs.add(in(part, perTop));
        }
        KindKey<ItemKey> top = key(items.get(2 * leaves));
        patterns.add(processing(topInputs, top));
        return new Wide(patterns, sources, top);
    }

    private static KindKey<ItemKey> key(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    private static PatternInput in(KindKey<ItemKey> key, long amount) {
        return new PatternInput(new PatternIngredient.Exact(key), amount, Optional.empty(), false);
    }

    private static CraftingPattern processing(List<PatternInput> inputs, KindKey<ItemKey> output) {
        return new CraftingPattern(CraftingPattern.Kind.PROCESSING, inputs, List.of(new PatternOutput(output, 1, 1f)),
                Optional.empty(), Optional.empty());
    }

    /** The test network: controller, storage device and the pattern host with {@code patterns}; returns the host. */
    static CraftingTestContent.Host network(GameTestHelper helper, List<CraftingPattern> patterns) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 100_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BlockPos hostPos = NetworkGameTests.at(3);
        helper.setBlock(hostPos, CraftingTestContent.HOST.get());
        CraftingTestContent.Host host = GameTestHelpers.getBlockEntity(helper, hostPos, CraftingTestContent.Host.class);
        host.setPatterns(patterns);
        return host;
    }

    static NetworkState network(CraftingTestContent.Host host) {
        NetworkState network = host.network();
        if (network == null) {
            throw new GameTestAssertException("the pattern host is in no network");
        }
        return network;
    }

    /** Places {@code parts} in a line south of the core at {@code core}. */
    static void parts(GameTestHelper helper, BlockPos core, List<Block> parts) {
        for (int i = 0; i < parts.size(); i++) {
            helper.setBlock(core.south(i + 1), parts.get(i));
        }
    }

    /** Plans one {@code wide.top()} and queues it for a player; fails the test on a refusal. */
    static CraftingJob submit(NetworkState network, Wide wide) {
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, wide.top(), 1);
        JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID()));
        return submission.job().orElseThrow(() -> new GameTestAssertException("refused: " + submission.refusal()));
    }

    /**
     * Twelve leaf steps of three crafts each on a tier-1 CPU with an elite co-processor: the first run sends one craft
     * of every leaf at once, where the tier alone allows two lanes, and by the end the host got exactly the three
     * sources per leaf the job took, while the two spare ones stay in storage.
     */
    private static void parallelInputs(GameTestHelper helper) {
        int leaves = 12;
        Wide wide = wide(leaves, 3);
        CraftingTestContent.Host host = network(helper, wide.patterns());
        host.countInputs = true;
        BlockPos core = NetworkGameTests.at(4);
        helper.setBlock(core, CpuContent.CORE_1.get());
        parts(helper, core,
                List.of(CpuContent.STORAGE.get(), CpuContent.STORAGE.get(), CpuContent.CO_PROCESSOR_ELITE.get()));
        long[] time = new long[1];
        helper.startSequence().thenWaitUntil(() -> network(host))
                .thenWaitUntil(() -> helper.assertValueEqual(cpu(helper, core).stats().lanes(),
                        tierLanes(0) + StorageServerConfig.CPU_CO_ELITE_LANES.getAsInt(),
                        "lanes with the elite co-processor"))
                .thenExecute(() -> {
                    NetworkState network = network(host);
                    for (KindKey<ItemKey> source : wide.sources()) {
                        NetworkGameTests.insert(network, source, 5);
                    }
                    submit(network, wide);
                    time[0] = helper.getLevel().getGameTime();
                    cpu(helper, core).work(time[0]);
                    helper.assertValueEqual(host.pushed, leaves, "every leaf sent in the first run");
                }).thenExecute(() -> {
                    for (int i = 0; i < 10 && host.pushed < 3 * leaves; i++) {
                        cpu(helper, core).work(++time[0]);
                    }
                    helper.assertValueEqual(host.pushed, 3 * leaves, "every leaf craft sent");
                    // More runs find nothing more to send.
                    cpu(helper, core).work(++time[0]);
                    NetworkState network = network(host);
                    for (KindKey<ItemKey> source : wide.sources()) {
                        helper.assertValueEqual(host.inputs.getLong(source), 3L, "handed over of " + source);
                        helper.assertValueEqual(network.contents().amount(source), 2L, "left in storage of " + source);
                    }
                }).thenSucceed();
    }
}
