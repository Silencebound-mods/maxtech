package dev.silencebound.maxtech.storage.cluster;

import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.multiblock.Need;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCluster;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.registry.ModContent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * The cluster lines (M7C item 22) of the controller and the crafting CPUs ({@link ClusterNeeds}): their lang keys,
 * their text, the Network tab's list and the line Lib's multiblock preview shows. The previews themselves are Lib's
 * ({@code ControllerMultiblock.PREVIEW}, {@link CpuCluster#PREVIEW}). Server thread, apart from {@link #text}.
 */
public final class ClusterLines {
    /** The Network tab's heading of the cluster lines. */
    public static final String HEADER_KEY = "gui.maxtech_storage.cluster_need.header";

    static {
        ModContent.CONTENT.translation(HEADER_KEY, "Clusters");
        text(ClusterNeeds.Kind.CONTROLLER_FREE, "Controller: %1$s of %2$s blocks, room for %3$s more");
        text(ClusterNeeds.Kind.CONTROLLER_FULL, "Controller full: %1$s of %2$s blocks; research raises the limit");
        text(ClusterNeeds.Kind.CONTROLLER_FULL_MAX, "Controller full: %1$s of %2$s blocks, the highest limit");
        text(ClusterNeeds.Kind.CONTROLLER_OVER,
                "Controller over its size limit: %1$s of %2$s blocks; the rest stay dark");
        text(ClusterNeeds.Kind.CONTROLLER_IDLE, "This block belongs to another controller");
        text(ClusterNeeds.Kind.CPU, "Crafting CPU tier %1$s at %4$s %5$s %6$s");
        text(ClusterNeeds.Kind.CPU_CONFLICT, "Another CPU core touches these parts: neither runs");
        text(ClusterNeeds.Kind.CPU_PART_LIMIT, "The part limit of %1$s is reached: more parts do not count");
        text(ClusterNeeds.Kind.CPU_STORAGE_MORE, "%1$s more storage blocks reach the tier's %2$s steps");
        text(ClusterNeeds.Kind.CPU_LANE_MORE, "%1$s more lane blocks reach the tier's %2$s lanes");
        text(ClusterNeeds.Kind.CPU_CACHE_MORE, "%1$s more cache blocks reach the tier's %2$s crafts per dispatch");
        text(ClusterNeeds.Kind.CPU_STORAGE_EXTRA, "%1$s storage blocks add nothing: the tier's step cap is reached");
        text(ClusterNeeds.Kind.CPU_LANE_EXTRA, "%1$s lane blocks add nothing: the tier's lane cap is reached");
        text(ClusterNeeds.Kind.CPU_CACHE_EXTRA, "%1$s cache blocks add nothing: the tier's batch cap is reached");
        text(ClusterNeeds.Kind.CPU_COMPLETE, "Every cap of the tier is reached");
        text(ClusterNeeds.Kind.CPU_CO_LANES, "Co-processors add %1$s lanes past the tier's cap (at most %2$s)");
        text(ClusterNeeds.Kind.CPU_CO_LOCKED, "%1$s co-processors add nothing until their research is done");
        text(ClusterNeeds.Kind.CPU_CO_EXTRA, "%1$s co-processor lanes add nothing: the cap of %2$s is reached");
    }

    private ClusterLines() {
    }

    /** Registers the lang keys; during mod construction. */
    public static void init() {
        // The static initialiser does the work.
    }

    /** Adds the controller cluster's line of {@code core} to {@code out}. Server thread. */
    public static void controllerNeeds(ControllerBlockEntity core, List<ClusterNeeds.Need> out) {
        ClusterNeeds.controller(core.getBlockPos().asLong(), core.blockCount(), core.cap(),
                StorageServerConfig.SIZE_MAX.getAsInt(), core.overCapacity(), core.isIdle(), out);
    }

    /**
     * The cluster lines of the network {@code core} runs: the controller's, then each CPU core in the network's (at
     * most {@link ClusterNeeds#MAX} lines). For the Network tab's cadence. Server thread.
     */
    public static List<ClusterNeeds.Need> networkNeeds(ControllerBlockEntity core, NetworkState network) {
        List<ClusterNeeds.Need> out = new ArrayList<>();
        controllerNeeds(core, out);
        List<JobQueue.Cpu> cpus = JobQueue.cpusIn(network.level());
        for (int i = 0; i < cpus.size() && out.size() < ClusterNeeds.MAX; i++) {
            if (cpus.get(i) instanceof CpuCoreBlockEntity cpu && cpu.network() == network) {
                CpuCluster.needs(cpu, out);
            }
        }
        return out.size() > ClusterNeeds.MAX ? new ArrayList<>(out.subList(0, ClusterNeeds.MAX)) : out;
    }

    /** The line of {@code need}. */
    public static Component text(ClusterNeeds.Need need) {
        BlockPos pos = BlockPos.of(need.pos());
        return Component.translatable(need.kind().key(), InfoFormat.number(need.a()), InfoFormat.number(need.b()),
                InfoFormat.number(need.c()), pos.getX(), pos.getY(), pos.getZ());
    }

    /** {@code need} as a line of Lib's multiblock preview. */
    public static Need line(ClusterNeeds.Need need) {
        BlockPos pos = BlockPos.of(need.pos());
        return Need.of(need.kind().key(), BlockInfoSink.Tone.valueOf(need.kind().tone().name()), need.a(), need.b(),
                need.c(), Component.literal(String.valueOf(pos.getX())), Component.literal(String.valueOf(pos.getY())),
                Component.literal(String.valueOf(pos.getZ())));
    }

    private static void text(ClusterNeeds.Kind kind, String english) {
        ModContent.CONTENT.translation(kind.key(), english);
    }
}
