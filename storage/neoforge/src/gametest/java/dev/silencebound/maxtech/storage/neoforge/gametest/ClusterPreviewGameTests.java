package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockPreviews;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.multiblock.Need;
import dev.silencebound.maxtech.lib.api.multiblock.PreviewSource;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.analyzer.NetworkOverview;
import dev.silencebound.maxtech.storage.cluster.ClusterNeeds;
import dev.silencebound.maxtech.storage.cluster.ClusterLines;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.ControllerMultiblock;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCluster;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuPart;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuStats;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuTier;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.network.NetworkState;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The cluster ghost preview (M7C item 22): the cells where a held block would join the nearest cluster, without cells
 * that are taken or that touch another core's cluster, the cluster's needs, and the Network tab's cluster lines.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ClusterPreviewGameTests {
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final String CONTROLLER = "cluster_preview_controller";
    private static final String CPU = "cluster_preview_cpu";

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        FUNCTIONS.register(CONTROLLER, () -> StorageTestEnvironment.clearing(ClusterPreviewGameTests::controller));
        FUNCTIONS.register(CPU, () -> StorageTestEnvironment.clearing(ClusterPreviewGameTests::cpu));
    }

    private ClusterPreviewGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> plain = event.registerEnvironment(MaxtechStorage.id("cluster_preview"),
                StorageTestEnvironment.plain());
        StorageTests.test(event, plain, CONTROLLER, MaxtechStorage.id("empty_16x12x16"), 200);
        StorageTests.test(event, plain, CPU, MaxtechStorage.id("empty_16x12x16"), 200);
    }

    /**
     * A two-block controller, stone on top of its first block, and a second two-block controller two cells east of the
     * first: Lib's preview for a held controller block (M7R) has both blocks as members, grows above the second block,
     * not into the stone and not next to the other controller (the two would merge); one more block helps while under
     * the size cap; the free room line; the overview carries the lines through its codec.
     */
    private static void controller(GameTestHelper helper) {
        BlockPos core = new BlockPos(3, 2, 5);
        BlockPos bank = core.east();
        BlockPos gap = bank.east();
        BlockPos otherBank = gap.east();
        BlockPos otherCore = otherBank.east();
        helper.setBlock(core, ControllerContent.CONTROLLER.get());
        helper.setBlock(core.above(), Blocks.STONE);
        helper.setBlock(bank, ControllerContent.CONTROLLER.get());
        helper.setBlock(otherCore, ControllerContent.CONTROLLER.get());
        helper.setBlock(otherBank, ControllerContent.CONTROLLER.get());
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(NetworkGameTests.controllerEntity(helper, core).blockCount(), 2,
                    "first multiblock");
            helper.assertValueEqual(NetworkGameTests.controllerEntity(helper, otherCore).blockCount(), 2,
                    "second multiblock");
        }).thenExecute(() -> {
            Multiblock<ControllerMultiblock.State> cluster = Multiblocks
                    .find(ControllerMultiblock.TYPE, helper.getLevel(), helper.absolutePos(core)).orElseThrow();
            helper.assertValueEqual(cluster.core(),
                    NetworkGameTests.controllerEntity(helper, core).getBlockPos().asLong(), "nearest controller");
            helper.assertTrue(cluster.contains(helper.absolutePos(bank).asLong()), "second block shown");
            helper.assertTrue(cluster.contains(helper.absolutePos(core).asLong()), "core shown");
            LongArrayList members = new LongArrayList(cluster.members());
            Collector out = new Collector();
            ControllerMultiblock.PREVIEW.preview(helper.getLevel(), cluster, members,
                    ControllerContent.CONTROLLER.get().defaultBlockState(), out);
            helper.assertTrue(out.growth.contains(helper.absolutePos(bank.above()).asLong()), "grows up");
            helper.assertFalse(out.growth.contains(helper.absolutePos(core.above()).asLong()), "not into stone");
            helper.assertFalse(out.growth.contains(helper.absolutePos(gap).asLong()),
                    "not next to another core's bank");
            helper.assertTrue(out.helps, "a third block is under the size cap");
            helper.assertFalse(cluster.conflict(), "no conflict");
            helper.assertValueEqual(out.needs.get(0).key(), ClusterNeeds.Kind.CONTROLLER_FREE.key(),
                    "room for more blocks line");

            ControllerBlockEntity entity = NetworkGameTests.controllerEntity(helper, core);
            NetworkState network = NetworkGameTests.state(helper, core);
            List<ClusterNeeds.Need> needs = ClusterLines.networkNeeds(entity, network);
            NetworkOverview overview = NetworkOverview.of(network,
                    new NetworkOverview.Cluster(entity.blockCount(), entity.cap(), entity.overCapacity(), needs));
            helper.assertValueEqual(overview.clusters(), needs, "overview carries the lines");
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            NetworkOverview.STREAM_CODEC.encode(buf, overview);
            helper.assertValueEqual(NetworkOverview.STREAM_CODEC.decode(buf).clusters(), needs, "through the codec");
        }).thenSucceed();
    }

    /**
     * A tier 1 core with one storage block, and a second core one cell beyond the cell east of that block: the preview
     * for a storage block grows above the block but not next to the other core, says how many more storage blocks reach
     * the step cap without a heading line, and a held storage block helps; a held core shows no growth (Lib's preview).
     */
    private static void cpu(GameTestHelper helper) {
        BlockPos core = new BlockPos(3, 2, 5);
        BlockPos storage = core.east();
        BlockPos gap = storage.east();
        BlockPos otherCore = gap.east();
        helper.setBlock(core, CpuContent.CORE_1.get());
        helper.setBlock(storage, CpuContent.STORAGE.get());
        helper.setBlock(otherCore, CpuContent.CORE_1.get());
        helper.startSequence().thenWaitUntil(() -> {
            CpuCoreBlockEntity entity = GameTestHelpers.getBlockEntity(helper, core, CpuCoreBlockEntity.class);
            helper.assertValueEqual(entity.count(CpuPart.STORAGE), 1, "one storage block");
            // A placed core's onLoad, which registers it, runs on a later tick than the placement.
            helper.assertTrue(JobQueue.cpusIn(helper.getLevel()).contains(entity), "core registered");
        }).thenExecute(() -> {
            Multiblock<CpuCluster.State> cluster = Multiblocks
                    .find(CpuCluster.TYPE, helper.getLevel(), helper.absolutePos(core)).orElseThrow();
            helper.assertValueEqual(cluster.core(), helper.absolutePos(core).asLong(), "the core");
            helper.assertTrue(cluster.contains(helper.absolutePos(storage).asLong()), "storage is a member");
            LongArrayList members = new LongArrayList(cluster.members());
            Collector out = new Collector();
            CpuCluster.PREVIEW.preview(helper.getLevel(), cluster, members,
                    CpuContent.STORAGE.get().defaultBlockState(), out);
            helper.assertTrue(out.growth.contains(helper.absolutePos(storage.above()).asLong()), "grows up");
            helper.assertFalse(out.growth.contains(helper.absolutePos(gap).asLong()), "not next to another core");
            int toCap = CpuStats.partsToCap(CpuStats.Caps.of(CpuTier.TIER_1), CpuStats.Parts.fromConfig(),
                    CpuPart.STORAGE);
            helper.assertValueEqual(out.helps, toCap > 1, "a storage block helps below the cap");
            if (toCap > 1) {
                helper.assertTrue(
                        out.needs.contains(CpuCluster.line(new ClusterNeeds.Need(ClusterNeeds.Kind.CPU_STORAGE_MORE,
                                cluster.core(), toCap - 1, CpuStats.Caps.of(CpuTier.TIER_1).maxSteps(), 0))),
                        "storage blocks still to add");
            }
            helper.assertFalse(out.needs.get(0).key().equals(ClusterNeeds.Kind.CPU.key()), "no heading");
            Collector heldCore = new Collector();
            CpuCluster.PREVIEW.preview(helper.getLevel(), cluster, members, CpuContent.CORE_1.get().defaultBlockState(),
                    heldCore);
            helper.assertTrue(heldCore.growth.isEmpty() && !heldCore.helps, "a held core grows nothing");
        }).thenSucceed();
    }

    /** Collects what a preview source sends. */
    private static final class Collector implements PreviewSource.Sink {
        final LongArrayList growth = new LongArrayList();
        final List<Need> needs = new ArrayList<>();
        boolean helps;

        @Override
        public void growth(long cell) {
            growth.add(cell);
        }

        @Override
        public boolean growthFull() {
            return growth.size() >= MultiblockPreviews.MAX_GROWTH;
        }

        @Override
        public void helps(boolean helps) {
            this.helps = helps;
        }

        @Override
        public void need(Need need) {
            needs.add(need);
        }
    }
}
