package dev.silencebound.maxtech.storage.crafting.cpu;

import dev.silencebound.maxtech.lib.api.info.BlockInfoRequest;
import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.StorageNetwork;
import dev.silencebound.maxtech.storage.cluster.ClusterNeeds;
import dev.silencebound.maxtech.storage.cluster.ClusterLines;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.job.JobDriver;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.job.JobToastPayload;
import dev.silencebound.maxtech.storage.network.ChannelFree;
import dev.silencebound.maxtech.storage.network.KeyListener;
import dev.silencebound.maxtech.storage.network.NetworkController;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlockEntity;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageTask;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import dev.silencebound.maxtech.storage.research.ResearchUnlocks;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A crafting CPU core (M7 C3 to C5, C16, C19): a storage device that runs one crafting job at a time with the caps of
 * its tier and cluster ({@link CpuStats}). Its job's progress lives in {@link CraftingRuns}, so the job survives the
 * core's chunk unloading; the core keeps only the job's id. It runs on its network's scheduler: while a job runs it
 * works every {@link JobDriver#RUN_TICKS} and pays FE per active lane, without a job it sleeps until the queue or an
 * event wakes it, and costs nothing. A job that ends unfinished returns what the CPU holds to storage; items storage
 * refuses drop, while fluids stay in the CPU, which stays busy and tries again when a drive cell stops being full, its
 * network changes or its backoff runs out. Breaking the core cancels its job the same way, except that fluids storage
 * refuses go to the network controller's recovery bin; without a controller, or with the bin turned off, they are lost.
 * For partial jobs it ran it listens to the missing keys and resumes them once storage holds them. The core holds no
 * channel ({@link ChannelFree}) and its part blocks are no devices, so a CPU uses none. Never ticks.
 */
public final class CpuCoreBlockEntity extends StorageDeviceBlockEntity implements JobQueue.Cpu, ChannelFree {
    private static final String JOB = "job";
    private static final String RETURNING = "returning";

    private final CpuTier tier;
    private final MultiblockCore<CpuCluster.State> core = Multiblocks.newCore(CpuCluster.TYPE);
    /** The core's view of its cluster once Lib knows it; Lib keeps a designated core's view while the core stands. */
    private @Nullable Multiblock<CpuCluster.State> view;
    /** Whether this core, loaded but unknown to Lib, joins its cluster on its next block tick. */
    private boolean join;
    private @Nullable UUID job;
    private final JobDriver driver = new JobDriver();
    private final Task task = new Task();
    private final Runnable wake = this::wakeTask;
    private final KeyListener missingListener = this::missingChanged;
    private final ObjectArrayList<StoredKey<?>> listened = new ObjectArrayList<>();
    private boolean resumeCheck;
    private boolean registered;
    /** Whether the job ended but storage has had no room yet for fluids the CPU holds; saved, for the glance. */
    private boolean returning;
    /** The network whose fill this core watches while returning, or null. */
    private @Nullable NetworkState watchedFill;

    public CpuCoreBlockEntity(BlockPos pos, BlockState state) {
        super(CpuContent.CORE_BLOCK_ENTITY.get(), pos, state);
        tier = state.getBlock() instanceof CpuCoreBlock core ? core.tier() : CpuTier.TIER_1;
    }

    @Override
    public Role role() {
        return Role.OTHER;
    }

    @Override
    public int tier() {
        return tier.level();
    }

    public CpuTier cpuTier() {
        return tier;
    }

    @Override
    public long position() {
        return worldPosition.asLong();
    }

    @Override
    public boolean busy() {
        return job != null;
    }

    /** The job running here, or null. */
    public @Nullable UUID job() {
        return job;
    }

    /** Whether another core touches this cluster, so this one runs nothing. Server side; false on a client. */
    public boolean conflict() {
        Multiblock<CpuCluster.State> cluster = multiblock();
        return cluster != null && cluster.conflict();
    }

    /** Parts of {@code part} in the cluster. Server side. */
    public int count(CpuPart part) {
        return cluster().count(part);
    }

    /**
     * What the cluster can do now; {@link CpuStats#NONE} in a conflict and until Lib knows the cluster (the tick after
     * a load). Server thread.
     */
    public CpuStats stats() {
        Multiblock<CpuCluster.State> cluster = multiblock();
        if (cluster == null || !cluster.formed()) {
            return CpuStats.NONE;
        }
        return CpuStats.of(CpuStats.Caps.of(tier), CpuStats.Parts.fromConfig(), count(CpuPart.STORAGE),
                count(CpuPart.LANE), count(CpuPart.CACHE), coLanes(CpuStats.CoProcessors.fromConfig()));
    }

    /**
     * Whether parts of {@code part} count here: always, but for a co-processor tier whose research the core's owner
     * team lacks (an unowned core counts all, as for other research checks). Server thread.
     */
    public boolean counts(CpuPart part) {
        ResourceLocation unlock = part.unlock();
        return unlock == null || !(level instanceof ServerLevel server)
                || ResearchUnlocks.isUnlocked(server, ownerRecord(), unlock);
    }

    /** Parts of {@code part} in {@code scan} that count ({@link #counts}). Server thread. */
    public int counted(CpuCluster.Scan scan, CpuPart part) {
        int count = scan.count(part);
        return count > 0 && counts(part) ? count : 0;
    }

    /** The lanes the counted co-processors of {@code scan} add, up to the co-processor cap. Server thread. */
    public int coLanes(CpuCluster.Scan scan, CpuStats.CoProcessors config) {
        return config.lanes(counted(scan, CpuPart.CO_PROCESSOR_BASIC), counted(scan, CpuPart.CO_PROCESSOR_ADVANCED),
                counted(scan, CpuPart.CO_PROCESSOR_ELITE));
    }

    /** The lanes the counted co-processors add. Server thread. */
    public int coLanes(CpuStats.CoProcessors config) {
        return coLanes(cluster(), config);
    }

    /**
     * The cluster's parts, counted again after a change; {@link CpuCluster.Scan#EMPTY} until Lib knows the cluster and
     * on a client. Server thread.
     */
    public CpuCluster.Scan cluster() {
        Multiblock<CpuCluster.State> cluster = multiblock();
        if (cluster == null || !(level instanceof ServerLevel server)) {
            return CpuCluster.Scan.EMPTY;
        }
        return cluster.state().scan(server, cluster);
    }

    @Override
    public int capacity() {
        return stats().steps();
    }

    @Override
    public boolean canRun(CraftingJob candidate) {
        return job == null && !conflict() && network() != null && candidate.steps().size() <= capacity();
    }

    @Override
    public boolean start(CraftingJob candidate) {
        if (!canRun(candidate)) {
            return false;
        }
        job = candidate.id();
        setChanged();
        wake(task);
        return true;
    }

    @Override
    public void cancel(UUID id) {
        if (!id.equals(job) || !(level instanceof ServerLevel server)) {
            return;
        }
        finishCancel(server, id, false);
    }

    /**
     * Cancels the job here: returns what the CPU holds and ends the job, or, while storage refuses fluids it holds and
     * the core is not {@code broken}, keeps the job as cancelling so this core stays busy and tries again.
     */
    private void finishCancel(ServerLevel server, UUID id, boolean broken) {
        CraftingJob current = CraftingJobs.get(server).get(id);
        JobRun run = CraftingRuns.get(server).get(id);
        if (current != null && run != null && !returnItems(server, run, broken, false)) {
            JobQueue.holdCancel(server, current, run);
            return;
        }
        job = null;
        setChanged();
        if (current != null && run != null) {
            JobQueue.ended(server, current, run, JobState.CANCELLED, network());
        }
    }

    /** From the block's tick: whether this core joins its cluster now, once after a load Lib did not know it at. */
    boolean takeJoin() {
        boolean now = join;
        join = false;
        return now;
    }

    /** From the block's tick, after joining: a waiting job may fit now. */
    void joined() {
        multiblock();
        wake(task);
    }

    /**
     * The cluster as Lib keeps it, or null until Lib knows this core (the tick after a load) and on a client. Looked up
     * once, then kept with the core's task listening to its changes. Server thread.
     */
    private @Nullable Multiblock<CpuCluster.State> multiblock() {
        Multiblock<CpuCluster.State> known = view;
        if (known == null && level instanceof ServerLevel server) {
            known = Multiblocks.core(CpuCluster.TYPE, server, worldPosition).orElse(null);
            if (known != null) {
                view = known;
                known.state().listen(wake);
            }
        }
        return known;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            JobQueue.register(server, this);
            registered = true;
            core.onLoad(server, worldPosition);
            if (multiblock() == null) {
                // Lib saves no CPU clusters: the core joins on its next block tick, as a block entity must not change
                // blocks while it loads.
                join = true;
                server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
            }
            schedule(task);
            listenMissing(server);
        }
    }

    @Override
    public void setRemoved() {
        if (!portUnloading && !isRemoved() && !PortSaving.skippingSideEffects()) {
            preRemoveSideEffects(worldPosition, getBlockState());
        }
        if (registered && level instanceof ServerLevel server) {
            JobQueue.unregister(server, this);
            registered = false;
        }
        watchFill(null);
        super.setRemoved();
    }

    private boolean portUnloading;

    @Override
    public void onChunkUnloaded() {
        portUnloading = true;
        core.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    /** Broken (not unloaded): the job is cancelled and the core's items go back. */
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        UUID current = job;
        if (current != null && level instanceof ServerLevel server) {
            finishCancel(server, current, true);
        }
        stopReturning();
    }

    @Override
    public void networkChanged(@Nullable StorageNetwork network) {
        super.networkChanged(network);
        wake(task);
    }

    /**
     * Puts the run's buffer into the job's network, or this core's, and drops the items neither takes. Returns whether
     * the buffer is empty now; the fluids storage refused stay in it and the core watches for room, unless the core is
     * {@code broken}: then they go to the target network's recovery bin, or are lost without one. With
     * {@code keepItems} (a partial job, which may still go on) refused items stay too while any fluid is held, and drop
     * only once storage has taken the fluids.
     */
    private boolean returnItems(ServerLevel server, JobRun run, boolean broken, boolean keepItems) {
        NetworkState target = JobDriver.network(server, run.origin());
        if (target == null) {
            target = network();
        }
        if (target != null && JobDriver.flushTo(target, run)) {
            stopReturning();
            return true;
        }
        if (!broken && keepItems && holdsOtherThanItems(run)) {
            hold(target);
            return false;
        }
        drop(server, JobDriver.drainItems(run));
        if (run.buffer().isEmpty()) {
            stopReturning();
            return true;
        }
        if (!broken) {
            hold(target);
            return false;
        }
        Object2LongMap<StoredKey<?>> left = JobDriver.drain(run);
        if (target != null && target.controllerDevice() instanceof NetworkController controller) {
            for (Object2LongMap.Entry<StoredKey<?>> entry : left.object2LongEntrySet()) {
                if (StorageKeys.storable(entry.getKey())) {
                    controller.voided(entry.getKey(), entry.getLongValue());
                }
            }
        }
        stopReturning();
        return true;
    }

    private static boolean holdsOtherThanItems(JobRun run) {
        for (StoredKey<?> key : run.buffer().keySet()) {
            if (key.type() != ResourceTypes.ITEM) {
                return true;
            }
        }
        return false;
    }

    private void hold(@Nullable NetworkState target) {
        watchFill(target);
        if (!returning) {
            returning = true;
            setChanged();
        }
    }

    private void drop(ServerLevel server, Object2LongMap<StoredKey<?>> items) {
        for (Object2LongMap.Entry<StoredKey<?>> entry : items.object2LongEntrySet()) {
            if (entry.getKey().key() instanceof ItemKey item) {
                long amount = entry.getLongValue();
                int max = item.item().getDefaultMaxStackSize();
                while (amount > 0) {
                    int count = (int) Math.min(amount, max);
                    Containers.dropItemStack(server, worldPosition.getX() + 0.5, worldPosition.getY() + 1,
                            worldPosition.getZ() + 0.5, item.toStack(count));
                    amount -= count;
                }
            }
        }
    }

    /** Wakes the task when a drive cell of {@code target} stops being full; moves the watch when the target moved. */
    @SuppressWarnings("ReferenceEquality") // networks by identity
    private void watchFill(@Nullable NetworkState target) {
        NetworkState watched = watchedFill;
        if (watched == target) {
            return;
        }
        if (watched != null) {
            watched.unwatchFill(wake);
        }
        watchedFill = target;
        if (target != null) {
            target.watchFill(wake);
        }
    }

    private void stopReturning() {
        if (returning) {
            returning = false;
            setChanged();
        }
        watchFill(null);
    }

    /**
     * Whether the CPU holds fluids of an ended job that storage has had no room for yet; server side, saved, so the
     * glance shows it right after a load.
     */
    public boolean returning() {
        return returning;
    }

    /** Listens to the missing keys of the partial jobs this core ran, so they resume when storage holds them. */
    private void listenMissing(ServerLevel server) {
        for (int i = 0; i < listened.size(); i++) {
            deviceLink().unlisten(listened.get(i), missingListener);
        }
        listened.clear();
        long self = position();
        for (JobRun run : CraftingRuns.get(server).all()) {
            CraftingJob partial = CraftingJobs.get(server).get(run.job());
            if (run.cpu() == self && partial != null && partial.state() == JobState.PARTIAL) {
                for (StoredKey<?> key : run.missing().keySet()) {
                    if (!listened.contains(key)) {
                        listened.add(key);
                        deviceLink().listen(key, missingListener);
                    }
                }
            }
        }
    }

    private void wakeTask() {
        wake(task);
    }

    private void missingChanged(StoredKey<?> key, long total) {
        if (total > 0) {
            resumeCheck = true;
            wake(task);
        }
    }

    /** Resumes the partial jobs this core ran whose every missing key storage now holds enough of. */
    private void checkResumes(ServerLevel server) {
        resumeCheck = false;
        long self = position();
        ObjectArrayList<UUID> ready = new ObjectArrayList<>();
        for (JobRun run : CraftingRuns.get(server).all()) {
            CraftingJob partial = CraftingJobs.get(server).get(run.job());
            NetworkState network = JobDriver.network(server, run.origin());
            if (run.cpu() != self || partial == null || partial.state() != JobState.PARTIAL || network == null) {
                continue;
            }
            boolean all = true;
            for (Object2LongMap.Entry<StoredKey<?>> entry : run.missing().object2LongEntrySet()) {
                if (network.amount(entry.getKey()) < entry.getLongValue()) {
                    all = false;
                    break;
                }
            }
            if (all) {
                ready.add(run.job());
            }
        }
        for (UUID id : ready) {
            JobQueue.resume(server, id);
        }
    }

    @Override
    public void addGlance(BlockInfoRequest request, BlockInfoSink sink) {
        if (conflict()) {
            sink.line(Component.translatable(CpuContent.INFO_CONFLICT));
            return;
        }
        if (level instanceof ServerLevel server && job != null) {
            CraftingJob current = CraftingJobs.get(server).get(job);
            JobRun run = CraftingRuns.get(server).get(job);
            if (current != null && run != null && (returning || run.cancelling())) {
                Component held = Component.empty();
                for (StoredKey<?> key : run.buffer().keySet()) {
                    held = JobToastPayload.name(key);
                    break;
                }
                sink.line(Component.translatable(CpuContent.INFO_RETURNING, held));
            } else if (current != null) {
                sink.line(Component.translatable(
                        run != null && run.stalled() ? CpuContent.INFO_STALLED : CpuContent.INFO_RUNNING,
                        InfoFormat.number(current.amount()), JobToastPayload.name(current.key())));
            }
        } else {
            sink.line(Component.translatable(CpuContent.INFO_IDLE));
        }
    }

    @Override
    public void addDetails(BlockInfoRequest request, BlockInfoSink sink) {
        if (!conflict()) {
            CpuStats stats = stats();
            sink.line(CpuContent.statsLine(stats));
            // What the cluster lacks or wastes (M7C item 22); the heading and the conflict are shown already.
            List<ClusterNeeds.Need> needs = new ArrayList<>();
            CpuCluster.needs(this, needs);
            for (ClusterNeeds.Need need : needs) {
                if (need.kind() != ClusterNeeds.Kind.CPU) {
                    sink.line(ClusterLines.text(need));
                }
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        ValueOutput output = TagValueOutput.wrap(PortSaving.reporter(this), registries, tag);
        super.saveAdditional(tag, registries);
        UUID current = job;
        if (current != null) {
            output.store(JOB, UUIDUtil.CODEC, current);
            if (returning) {
                output.putBoolean(RETURNING, true);
            }
        }
    }

    @Override
    protected void loadSaved(ValueInput input) {
        super.loadSaved(input);
        job = input.read(JOB, UUIDUtil.CODEC).orElse(null);
        returning = job != null && input.getBooleanOr(RETURNING, false);
    }

    /** The core's work on its network's scheduler. */
    private final class Task implements StorageTask {
        @Override
        public int run(StorageTransfer transfer, long gameTime) {
            return work(gameTime);
        }
    }

    /**
     * One run of the core's task: resume checks, the queue when idle, the job's next step when running. Returns when to
     * run next, as a {@link StorageTask} does. Public for the perf GameTest, which times it; server thread.
     */
    public int work(long gameTime) {
        if (!(level instanceof ServerLevel server)) {
            return StorageTask.WAIT;
        }
        if (resumeCheck) {
            checkResumes(server);
        }
        UUID id = job;
        if (id == null) {
            JobQueue.assign(server);
            return job == null ? StorageTask.WAIT : StorageTask.NEXT_TICK;
        }
        CraftingJob current = CraftingJobs.get(server).get(id);
        JobRun run = CraftingRuns.get(server).get(id);
        if (current == null || run == null || current.state() != JobState.RUNNING) {
            job = null;
            setChanged();
            stopReturning();
            JobQueue.assign(server);
            return StorageTask.WAIT;
        }
        if (run.cancelling()) {
            finishCancel(server, id, false);
            return job == null ? StorageTask.WAIT : StorageTask.IDLE;
        }
        if (multiblock() == null) {
            // Loaded but not joined yet: no lanes to run on; the join wakes the task.
            return StorageTask.WAIT;
        }
        run.wake(wake);
        JobQueue.resumed(server, run);
        CpuStats stats = stats();
        int next = driver.run(server, current, run,
                new JobDriver.Limits(stats.lanes(), stats.batch(), stats.muPerLane()), network(), gameTime);
        CraftingRuns.get(server).touched();
        if (next == JobDriver.CANCELLED && !returnItems(server, run, false, false)) {
            JobQueue.holdCancel(server, current, run);
            return StorageTask.IDLE;
        }
        if (next == JobDriver.PARTIAL && !returnItems(server, run, false, true)) {
            // Stays running until storage takes the fluids, then ends partial; new materials may let it go on.
            return StorageTask.IDLE;
        }
        if (next == JobDriver.DONE || next == JobDriver.PARTIAL || next == JobDriver.CANCELLED) {
            job = null;
            setChanged();
            JobState end = JobState.CANCELLED;
            if (next == JobDriver.DONE) {
                end = JobState.DONE;
            } else if (next == JobDriver.PARTIAL) {
                end = JobState.PARTIAL;
            }
            // Partial, or cancelled because classic mode could not start it for want of materials or a step has
            // no recipe: a failure.
            JobQueue.ended(server, current, run, end, network(), next != JobDriver.DONE);
            listenMissing(server);
            return job == null ? StorageTask.WAIT : StorageTask.NEXT_TICK;
        }
        if (returning) {
            // A held partial job went on with new materials; it returns the fluids when it ends again.
            stopReturning();
        }
        return next;
    }
}
