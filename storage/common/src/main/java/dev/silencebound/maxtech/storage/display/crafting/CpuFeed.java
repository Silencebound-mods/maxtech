package dev.silencebound.maxtech.storage.display.crafting;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.job.JobDriver;
import dev.silencebound.maxtech.storage.crafting.job.JobEstimate;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.job.JobToastPayload;
import dev.silencebound.maxtech.storage.crafting.recipe.NetworkRecipes;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerCounts;
import dev.silencebound.maxtech.storage.display.RowFeed;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * The crafting CPUs screen's feed: every CPU on the network or one linked to it (as the job queue assigns jobs), read
 * from the queue's list of loaded cores, so no block entity is looked up. {@code list} picks the mode: false is one row
 * per CPU, true the steps running now. Job changes arrive through {@link CraftingWatch}, and in list mode the status
 * changes of the network's workers (recipe book PR 13: each Recipe Book step names its group's load, "2 of 5 busy", and
 * the stuck reason while the group holds it up); progress between them has no event, so while someone sees the screen
 * the rows are read again every {@link CraftingFeed#REFRESH_TICKS} ticks. Server thread.
 */
public final class CpuFeed implements RowFeed {
    private final RowFeed.Screen screen;
    private final boolean list;
    private final Runnable changed = this::changed;
    private final NetworkRecipes.StatusListener statusChanged = (worker, from, to) -> changed();
    private @Nullable NetworkState bound;

    public CpuFeed(RowFeed.Screen screen, boolean list) {
        this.screen = screen;
        this.list = list;
    }

    @Override
    public void bind(@Nullable NetworkState network) {
        unbind();
        bound = network;
        if (network != null) {
            CraftingWatch.listen(network.level(), changed);
            if (list) {
                network.recipes().listen(statusChanged);
            }
            screen.rowsChanged();
        }
    }

    @Override
    public void unbind() {
        NetworkState network = bound;
        if (network != null) {
            CraftingWatch.unlisten(network.level(), changed);
            network.recipes().unlisten(statusChanged);
        }
        bound = null;
    }

    private void changed() {
        screen.rowsChanged();
    }

    @Override
    public int refreshTicks() {
        return CraftingFeed.REFRESH_TICKS;
    }

    @Override
    public ScreenRows rows(NetworkState network, long gameTime) {
        ServerLevel level = (ServerLevel) network.level();
        List<CpuCoreBlockEntity> cores = cores(level, network);
        CraftingJobs jobs = CraftingJobs.get(level);
        CraftingRuns runs = CraftingRuns.get(level);
        if (list) {
            List<CpuRows.Step> steps = new ArrayList<>();
            for (int c = 0; c < cores.size(); c++) {
                CraftingJob job = job(cores.get(c), jobs);
                if (job != null) {
                    addSteps(level, steps, c, job, runs.get(job.id()));
                }
            }
            return CpuRows.list(steps);
        }
        List<CpuRows.Line> lines = new ArrayList<>(cores.size());
        for (int c = 0; c < cores.size(); c++) {
            CpuCoreBlockEntity core = cores.get(c);
            CraftingJob job = job(core, jobs);
            if (job == null) {
                lines.add(new CpuRows.Line(c + 1, null, null, core.conflict(), 0, 0, false, -1));
                continue;
            }
            JobRun run = runs.get(job.id());
            long crafts = 0;
            long left = 0;
            for (int i = 0; i < job.steps().size(); i++) {
                crafts += Math.max(0, job.steps().get(i).crafts());
                left += CraftingSession.left(job, run, i);
            }
            Component name = Component.translatable(CraftingTexts.ROW, JobToastPayload.name(job.key()),
                    AmountFormat.compact(job.amount()));
            Item icon = job.key().key() instanceof ItemKey item ? item.item() : null;
            lines.add(new CpuRows.Line(c + 1, name, icon, core.conflict(), crafts, left, run != null && run.stalled(),
                    run == null ? -1 : JobEstimate.elapsed(run.startedAt(), gameTime)));
        }
        return CpuRows.lines(lines);
    }

    private static @Nullable CraftingJob job(CpuCoreBlockEntity core, CraftingJobs jobs) {
        return core.job() == null ? null : jobs.get(core.job());
    }

    private static void addSteps(ServerLevel level, List<CpuRows.Step> out, int cpu, CraftingJob job,
            @Nullable JobRun run) {
        if (run == null) {
            return;
        }
        for (int i = 0; i < job.steps().size(); i++) {
            CraftingJob.Step step = job.steps().get(i);
            if (step.crafts() <= 0) {
                continue;
            }
            Item icon = step.key().key() instanceof ItemKey item ? item.item() : null;
            Recipe recipe = step.pattern() >= 0 ? job.recipeOf(step.pattern()) : null;
            NetworkState network = JobDriver.network(level, run.origin());
            WorkerCounts workers = recipe == null || network == null ? null : WorkerCounts.of(network, recipe.worker());
            out.add(new CpuRows.Step(JobToastPayload.name(step.key()), icon, step.crafts(),
                    CraftingSession.left(job, run, i), run.inflight(i), cpu * 4096 + i, workers));
        }
    }

    /** The loaded cores on {@code network} or a linked one, in position order so a CPU keeps its number. */
    private static List<CpuCoreBlockEntity> cores(ServerLevel level, NetworkState network) {
        List<CpuCoreBlockEntity> out = new ArrayList<>();
        for (JobQueue.Cpu cpu : JobQueue.cpusIn(level)) {
            NetworkState home = cpu.network();
            if (cpu instanceof CpuCoreBlockEntity core && home != null && (home == network || network.linkedTo(home))) {
                out.add(core);
            }
        }
        out.sort((a, b) -> Long.compare(a.position(), b.position()));
        return out;
    }
}
