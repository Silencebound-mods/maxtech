package dev.silencebound.maxtech.storage.crafting.cpu;

import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.sync.ClientSyncedList;
import dev.silencebound.maxtech.lib.sync.SyncedListHolder;
import dev.silencebound.maxtech.lib.sync.SyncedListType;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.job.JobDriver;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.recipe.NetworkRecipes;
import dev.silencebound.maxtech.storage.crafting.request.CraftingClientData;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.JobViewMenu;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerCounts;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.registry.ModMenus;
import dev.silencebound.maxtech.storage.shim.NameCache;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A crafting CPU's progress view (owner decision 2026-12-01), slotless. Opens for players with access to the core's
 * network and stays open while they keep it and stay in reach. On the server, once the screen asked ({@link #WATCH}),
 * it watches the core's own job through a job-only {@link CraftingSession} (the job's tree, progress deltas, tiles and
 * stuck providers, as the terminal's jobs screen gets them; only while the viewer may access the job's network too,
 * which can be a linked one; a job the session cannot watch is tried again every
 * {@link CraftingSession#STATUS_INTERVAL} ticks) and sends a {@link CpuStatus} when the job, the CPU or the job's
 * progress changed, at most every {@link CraftingSession#STATUS_INTERVAL} ticks for progress. Nothing about other jobs
 * is ever sent. {@link #CANCEL} cancels the core's job with the jobs screen's rule and action. No ticker: the work runs
 * in {@link #broadcastChanges()} while the menu is open. Server state is null on the client.
 */
public final class CpuMenu extends AbstractContainerMenu implements SyncedListHolder, JobViewMenu {
    /** Button: the screen is ready; start sending. */
    public static final int WATCH = 0;
    /** Button: cancel the core's job. */
    public static final int CANCEL = 1;
    public static final String NO_NETWORK_KEY = "message." + MaxtechStorage.MOD_ID + ".crafting_cpu.no_network";
    public static final String DENIED_KEY = "message." + MaxtechStorage.MOD_ID + ".crafting_cpu.denied";
    /** Reach beyond the block's own edge, as for the terminals. */
    private static final double RANGE_BUFFER = 4.0;

    private final @Nullable CpuCoreBlockEntity core;
    private final @Nullable Player viewer;
    /** The CPU block the view was opened from (the core or one of its parts), which the viewer must stay near. */
    private final @Nullable BlockPos opened;
    private final @Nullable Consumer<CustomPacketPayload> sender;
    private final @Nullable CraftingSession session;
    private final CraftingClientData data = new CraftingClientData();
    private @Nullable CpuStatus status;
    private int statusVersion;

    private boolean watching;
    private boolean sentOnce;
    /** The job the session watches. */
    private @Nullable UUID watchedJob;
    /** The job the last status named. */
    private @Nullable UUID sentJob;
    private long sentVersion = Long.MIN_VALUE;
    private CpuStats sentStats = CpuStats.NONE;
    private boolean sentConflict;
    private long nextStatus;
    /** The job the session could not watch last, and when to try it again. */
    private @Nullable UUID failedJob;
    private long nextWatch;
    /** The job network's recipes this view listens to for worker status changes (recipe book PR 13), or null. */
    private @Nullable NetworkRecipes listened;
    private long listenedGeneration = -1;
    /** A worker's status changed since the last status: the worker counts are sent again. */
    private boolean workersDirty;
    private final NetworkRecipes.StatusListener statusListener = (worker, from, to) -> workersDirty = true;

    private CpuMenu(int containerId, @Nullable CpuCoreBlockEntity core, @Nullable Player player,
            @Nullable Consumer<CustomPacketPayload> sender, @Nullable BlockPos opened) {
        super(ModMenus.CRAFTING_CPU.get(), containerId);
        this.core = core;
        this.viewer = player;
        this.opened = opened;
        this.sender = sender;
        this.session = core == null || player == null || sender == null
                ? null
                : new CraftingSession(containerId, player, this::jobNetwork, sender).jobOnly();
    }

    /** The client's menu; the core's position travels for nothing but symmetry with other menus. */
    public static CpuMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        return new CpuMenu(containerId, null, null, null, null);
    }

    /**
     * The server's menu for {@code player} on {@code core}, sending its payloads through {@code sender}: the player's
     * connection normally, a recorder in tests.
     */
    public static CpuMenu server(int containerId, Player player, CpuCoreBlockEntity core,
            Consumer<CustomPacketPayload> sender) {
        return new CpuMenu(containerId, core, player, sender, core.getBlockPos());
    }

    /** Whether {@code player} may open {@code core}'s view: it is on a network that lets them in. Server thread. */
    public static boolean mayOpen(Player player, CpuCoreBlockEntity core) {
        NetworkState network = core.network();
        return network != null && network.canAccess(player);
    }

    /** Opens the view for {@code player}, or says why not in the action bar; true when it opened. */
    public static boolean use(ServerPlayer player, CpuCoreBlockEntity core, Component title) {
        return use(player, core, title, core.getBlockPos());
    }

    /**
     * {@link #use(ServerPlayer, CpuCoreBlockEntity, Component)} from the CPU block at {@code opened}, a part of the
     * core's cluster: the view stays open while the player is near that block.
     */
    public static boolean use(ServerPlayer player, CpuCoreBlockEntity core, Component title, BlockPos opened) {
        if (core.network() == null) {
            player.displayClientMessage(Component.translatable(NO_NETWORK_KEY), true);
            return false;
        }
        if (!mayOpen(player, core)) {
            player.displayClientMessage(Component.translatable(DENIED_KEY), true);
            return false;
        }
        BlockPos pos = core.getBlockPos();
        Platform.get().menus().open(player,
                new SimpleMenuProvider(
                        (id, inventory, opener) -> new CpuMenu(id, core, player,
                                payload -> Platform.get().network().sendToPlayer(player, payload), opened.immutable()),
                        title),
                buffer -> buffer.writeBlockPos(pos));
        return true;
    }

    /**
     * The network whose storage the core's job uses (it may be a linked one), else the core's own; null when the viewer
     * may not access it, so a job from a network they cannot see is never sent or cancelled from here.
     */
    private @Nullable NetworkState jobNetwork() {
        CpuCoreBlockEntity at = core;
        Player player = viewer;
        if (at == null || player == null || !(at.getLevel() instanceof ServerLevel level)) {
            return null;
        }
        UUID job = at.job();
        JobRun run = job == null ? null : CraftingRuns.get(level).get(job);
        NetworkState origin = run == null ? null : JobDriver.network(level, run.origin());
        NetworkState network = origin != null ? origin : at.network();
        return network != null && network.canAccess(player) ? network : null;
    }

    /** The core whose job this view shows; null on the client. */
    public @Nullable CpuCoreBlockEntity core() {
        return core;
    }

    /** The last status the server sent; null before the first. Client side. */
    public @Nullable CpuStatus status() {
        return status;
    }

    /** Bumped with every status, so the screen can rebuild what it derives from it. Client side. */
    public int statusVersion() {
        return statusVersion;
    }

    /** Takes a status the server sent for this menu; an idle CPU forgets the last job. Client side. */
    public void accept(CpuStatus received) {
        status = received;
        statusVersion++;
        if (received.job().isEmpty() && data.job() != null) {
            data.clearJob();
        }
    }

    @Override
    public CraftingClientData craftingData() {
        return data;
    }

    @Override
    @SuppressWarnings("unchecked") // the menu holds exactly one list, of this type
    public <E> @Nullable ClientSyncedList<E> syncedList(SyncedListType<E> type) {
        return type.payloadType().equals(RequestContent.PROGRESS.payloadType())
                ? (ClientSyncedList<E>) data.progress()
                : null;
    }

    @Override
    public boolean clickMenuButton(Player clicker, int id) {
        CpuCoreBlockEntity at = core;
        CraftingSession current = session;
        if (at == null || current == null) {
            return false;
        }
        if (id == WATCH) {
            watching = true;
            sentOnce = false;
            watchedJob = null;
            failedJob = null;
            return true;
        }
        UUID job = at.job();
        if (id != CANCEL || job == null) {
            return false;
        }
        // The jobs screen's own action and rule: craft access, and the requester or full access.
        return current.handle(new RequestPayloads.Request(containerId, RequestPayloads.Action.CANCEL_JOB, 0,
                Optional.empty(), 0, Optional.of(job)));
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        CpuCoreBlockEntity at = core;
        CraftingSession current = session;
        Consumer<CustomPacketPayload> out = sender;
        if (!watching || at == null || current == null || out == null
                || !(at.getLevel() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        UUID job = at.job();
        if (!Objects.equals(job, watchedJob) && (!Objects.equals(job, failedJob) || now >= nextWatch)) {
            if (job == null) {
                current.unwatch();
                watchedJob = null;
            } else if (current.watch(job)) {
                watchedJob = job;
                failedJob = null;
            } else {
                // The session cannot find the job yet (its network is forming) or the viewer may not see its network.
                failedJob = job;
                nextWatch = now + CraftingSession.STATUS_INTERVAL;
            }
        }
        JobRun run = job == null ? null : CraftingRuns.get(level).get(job);
        long version = run == null ? -1 : run.version();
        CpuStats stats = at.stats();
        NetworkState network = job == null ? null : jobNetwork();
        listen(network);
        boolean changed = !sentOnce || !Objects.equals(job, sentJob) || !stats.equals(sentStats)
                || at.conflict() != sentConflict || workersDirty;
        if (changed || (version != sentVersion && now >= nextStatus)) {
            sentJob = job;
            sentOnce = true;
            sentVersion = version;
            sentStats = stats;
            sentConflict = at.conflict();
            workersDirty = false;
            nextStatus = now + CraftingSession.STATUS_INTERVAL;
            out.accept(status(level, at, job, run, stats, network));
        }
        current.tick(now);
    }

    /**
     * Listens to {@code network}'s worker statuses instead of the network listened to before; a status change or a
     * worker joining or leaving marks the worker counts for sending.
     */
    private void listen(@Nullable NetworkState network) {
        NetworkRecipes now = network == null ? null : network.recipes();
        if (now != listened) {
            if (listened != null) {
                listened.unlisten(statusListener);
            }
            if (now != null) {
                now.listen(statusListener);
            }
            listened = now;
            workersDirty = true;
        }
        if (now != null && now.generation() != listenedGeneration) {
            listenedGeneration = now.generation();
            workersDirty = true;
        }
    }

    private CpuStatus status(ServerLevel level, CpuCoreBlockEntity at, @Nullable UUID id, @Nullable JobRun run,
            CpuStats stats, @Nullable NetworkState network) {
        CraftingJob job = id == null ? null : CraftingJobs.get(level).get(id);
        long crafts = 0;
        long left = 0;
        List<CpuStatus.Flight> flights = new ArrayList<>();
        List<CpuStatus.Workers> workers = new ArrayList<>();
        if (job != null) {
            List<CraftingJob.Step> steps = job.steps();
            for (int i = 0; i < steps.size(); i++) {
                crafts += Math.max(0, steps.get(i).crafts());
                left += CraftingSession.left(job, run, i);
                long flying = run == null ? 0 : run.inflight(i);
                if (flying > 0 && flights.size() < CpuStatus.MAX_FLIGHTS) {
                    flights.add(new CpuStatus.Flight(i, flying));
                }
                Recipe recipe = steps.get(i).pattern() >= 0 ? job.recipeOf(steps.get(i).pattern()) : null;
                if (network != null && recipe != null && steps.get(i).crafts() > 0
                        && workers.size() < CpuStatus.MAX_FLIGHTS) {
                    workers.add(CpuStatus.Workers.of(i, WorkerCounts.of(network, recipe.worker())));
                }
            }
        }
        return new CpuStatus(containerId, at.cpuTier().level(), stats, at.conflict(), Optional.ofNullable(id),
                run == null ? JobRun.NO_TIME : run.startedAt(), crafts, left, run != null && run.stalled(), flights,
                starter(level, job), workers);
    }

    /** The name of the player who asked for {@code job}: online, else from the name cache; empty if none or unknown. */
    private static String starter(ServerLevel level, @Nullable CraftingJob job) {
        UUID who = job == null ? null : job.requester().orElse(null);
        if (who == null) {
            return "";
        }
        ServerPlayer online = level.getServer().getPlayerList().getPlayer(who);
        String name = online != null
                ? online.getGameProfile().getName()
                : NameCache.of(level.getServer()).get(who).map(GameProfile::getName).orElse("");
        return name.length() > CpuStatus.MAX_STARTER ? name.substring(0, CpuStatus.MAX_STARTER) : name;
    }

    @Override
    public void removed(Player leaving) {
        super.removed(leaving);
        listen(null);
        CraftingSession current = session;
        if (current != null) {
            current.close();
        }
    }

    @Override
    public ItemStack quickMoveStack(Player clicker, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player viewer) {
        CpuCoreBlockEntity at = core;
        BlockPos near = opened;
        return at == null || near == null
                || (!at.isRemoved() && viewer.canInteractWithBlock(near, RANGE_BUFFER) && mayOpen(viewer, at));
    }
}
