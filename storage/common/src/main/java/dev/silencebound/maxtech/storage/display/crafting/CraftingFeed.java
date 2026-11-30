package dev.silencebound.maxtech.storage.display.crafting;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.job.JobToastPayload;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.display.RowFeed;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A crafting status screen's feed: the network's unfinished crafting jobs, newest first, each with its item, amount, a
 * progress bar and its state (waiting for a CPU, running, waiting for ingredients, or stuck with the provider's
 * reason). Job changes (submitted, started, ended, resumed) arrive through {@link JobQueue#listen}; progress between
 * them has no event, so while someone sees the screen the rows are read again every {@link #REFRESH_TICKS} ticks. A
 * click on a row is not handled. Server thread.
 */
public final class CraftingFeed implements RowFeed {
    /** Ticks between two reads while someone sees the screen (2 seconds). */
    public static final int REFRESH_TICKS = 40;

    private final RowFeed.Screen screen;
    private final Runnable changed = this::changed;
    private @Nullable NetworkState bound;

    public CraftingFeed(RowFeed.Screen screen) {
        this.screen = screen;
    }

    /** Hooks into the job queue; once from the display content's init. */
    public static void init() {
        CraftingWatch.init();
    }

    @Override
    public void bind(@Nullable NetworkState network) {
        unbind();
        bound = network;
        if (network != null) {
            CraftingWatch.listen(network.level(), changed);
            screen.rowsChanged();
        }
    }

    @Override
    public void unbind() {
        NetworkState network = bound;
        if (network != null) {
            CraftingWatch.unlisten(network.level(), changed);
        }
        bound = null;
    }

    private void changed() {
        screen.rowsChanged();
    }

    @Override
    public int refreshTicks() {
        return REFRESH_TICKS;
    }

    @Override
    public ScreenRows rows(NetworkState network, long gameTime) {
        List<CraftingJob> jobs = new ArrayList<>(JobQueue.jobsOn(network));
        jobs.sort((a, b) -> Long.compare(b.created(), a.created()));
        Component title = Component.translatable(CraftingTexts.TITLE);
        if (jobs.isEmpty()) {
            return new ScreenRows(title, Component.translatable(CraftingTexts.STATUS, 0, 0), ScreenRows.NO_FILL,
                    List.of(ScreenRows.Row.of(ScreenRows.DIM, Component.translatable(CraftingTexts.EMPTY),
                            Component.empty())));
        }
        List<ScreenRows.Row> rows = new ArrayList<>(Math.min(jobs.size(), ScreenRows.MAX_ROWS));
        int held = 0;
        for (CraftingJob job : jobs) {
            ScreenRows.Row row = row(network, job);
            if (row.tone() == ScreenRows.BAD || row.tone() == ScreenRows.WARN) {
                held++;
            }
            if (rows.size() < ScreenRows.MAX_ROWS) {
                rows.add(row);
            }
        }
        return new ScreenRows(title, Component.translatable(CraftingTexts.STATUS, jobs.size(), held),
                ScreenRows.NO_FILL, rows);
    }

    private static ScreenRows.Row row(NetworkState network, CraftingJob job) {
        JobRun run = JobQueue.progress(network.level(), job.id());
        int fill = fill(job, run);
        Component text = Component.translatable(CraftingTexts.ROW, JobToastPayload.name(job.key()),
                AmountFormat.compact(job.amount()));
        ScreenRows.Row row;
        if (run == null || job.state() == JobState.PLANNED) {
            row = ScreenRows.Row.of(ScreenRows.DIM, text, Component.translatable(CraftingTexts.QUEUED));
        } else {
            List<RequestPayloads.Stuck> stuck = CraftingSession.stuck(network, job, run);
            if (!stuck.isEmpty()) {
                StuckReason reason = stuck.getFirst().reason();
                row = ScreenRows.Row.of(reason.lock() ? ScreenRows.WARN : ScreenRows.BAD, text,
                        Component.translatable(CraftingTexts.STUCK, Component.translatable(reason.translationKey())));
            } else if (run.stalled()) {
                row = ScreenRows.Row.of(ScreenRows.BAD, text, Component.translatable(CraftingTexts.STUCK,
                        Component.translatable(StuckReason.NO_POWER.translationKey())));
            } else if (job.state() == JobState.PARTIAL || !run.missing().isEmpty() || !run.need().isEmpty()) {
                row = ScreenRows.Row.of(ScreenRows.WARN, text, Component.translatable(CraftingTexts.WAITING));
            } else {
                row = ScreenRows.Row.of(ScreenRows.GOOD, text,
                        Component.translatable(CraftingTexts.RUNNING, fill == ScreenRows.NO_FILL ? 0 : fill / 10));
            }
        }
        row = row.withFill(fill);
        return job.key().key() instanceof ItemKey item ? row.withIcon(item.item()) : row;
    }

    /**
     * How far job {@code job} is, in per mille of its crafts whose output came back ({@link ScreenRows#perMille}), as
     * the job view counts it; {@link ScreenRows#NO_FILL} for a job without crafts. Custom display templates read it
     * too.
     */
    public static int fill(CraftingJob job, @Nullable JobRun run) {
        long crafts = 0;
        long left = 0;
        for (int i = 0; i < job.steps().size(); i++) {
            crafts += Math.max(0, job.steps().get(i).crafts());
            left += left(job, run, i);
        }
        return ScreenRows.perMille(crafts - left, crafts);
    }

    /** Crafts step {@code step} still has to run: its crafts less those whose output came back (as the job view). */
    private static long left(CraftingJob job, @Nullable JobRun run, int step) {
        CraftingJob.Step s = job.steps().get(step);
        if (s.crafts() <= 0 || job.state() == JobState.DONE) {
            return 0;
        }
        if (run == null) {
            return s.crafts();
        }
        long perCraft = Math.max(1, Math.ceilDiv(s.toCraft(), s.crafts()));
        return Math.max(0, s.crafts() - run.received(step) / perCraft);
    }
}
