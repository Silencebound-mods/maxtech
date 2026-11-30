package dev.silencebound.maxtech.storage.display.crafting;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.job.JobToastPayload;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The rows of one crafting job for the blockers and steps views (screens and layout-script widgets): the job is the
 * newest one making the picked item, else the newest running one, else the newest unfinished one, so a screen moves on
 * by itself when its job ends. Blockers lists only what holds the job up (no free CPU, no power, a provider's stuck
 * reason, an ingredient the network lacks with the missing amount); steps lists every step that crafts, in the order
 * they run, with crafts done of total and its state. Reads the job queue and the job's progress; changes nothing.
 * Server thread.
 */
public final class CraftingDetail {
    /** Which rows to build. */
    public enum View {
        BLOCKERS, STEPS
    }

    private CraftingDetail() {
    }

    /**
     * The job to show: the newest of {@code jobs} making {@code wanted}, else the newest running one, else the newest;
     * null for no jobs. A tie in creation time goes to the later in the list.
     */
    public static @Nullable CraftingJob pick(List<CraftingJob> jobs, @Nullable KindKey<?> wanted) {
        CraftingJob picked = null;
        CraftingJob running = null;
        CraftingJob any = null;
        for (int i = 0; i < jobs.size(); i++) {
            CraftingJob job = jobs.get(i);
            if (wanted != null && job.key().equals(wanted) && (picked == null || job.created() >= picked.created())) {
                picked = job;
            }
            if (job.state() == JobState.RUNNING && (running == null || job.created() >= running.created())) {
                running = job;
            }
            if (any == null || job.created() >= any.created()) {
                any = job;
            }
        }
        return picked != null ? picked : running != null ? running : any;
    }

    /** The rows of {@code view} for the job {@link #pick} chooses on {@code network}. */
    public static ScreenRows rows(NetworkState network, View view, @Nullable KindKey<?> wanted) {
        Component title = Component
                .translatable(view == View.BLOCKERS ? CraftingTexts.BLOCKERS_TITLE : CraftingTexts.STEPS_TITLE);
        CraftingJob job = pick(JobQueue.jobsOn(network), wanted);
        if (job == null) {
            return new ScreenRows(title, Component.empty(), ScreenRows.NO_FILL, List.of(ScreenRows.Row
                    .of(ScreenRows.DIM, Component.translatable(CraftingTexts.NO_JOB), Component.empty())));
        }
        JobRun run = JobQueue.progress(network.level(), job.id());
        boolean queued = run == null || job.state() == JobState.PLANNED;
        List<RequestPayloads.Stuck> stuck = queued ? List.of() : CraftingSession.stuck(network, job, run);
        Component status = Component.translatable(CraftingTexts.JOB, JobToastPayload.name(job.key()),
                AmountFormat.compact(job.amount()));
        List<ScreenRows.Row> rows = view == View.BLOCKERS
                ? blockers(job, run, queued, stuck)
                : steps(job, run, queued, stuck);
        return new ScreenRows(title, status, CraftingFeed.fill(job, run), rows);
    }

    private static List<ScreenRows.Row> blockers(CraftingJob job, @Nullable JobRun run, boolean queued,
            List<RequestPayloads.Stuck> stuck) {
        List<ScreenRows.Row> rows = new ArrayList<>(4);
        if (run == null || queued) {
            rows.add(row(job.key(), job.amount(), ScreenRows.WARN, Component.translatable(CraftingTexts.NEEDS_CPU)));
            return rows;
        }
        for (int i = 0; i < stuck.size(); i++) {
            RequestPayloads.Stuck one = stuck.get(i);
            KindKey<?> key = StorageKeys.of(one.key());
            rows.add(row(key, remaining(job, run, key), one.reason().lock() ? ScreenRows.WARN : ScreenRows.BAD,
                    Component.translatable(one.reason().translationKey())));
        }
        if (run.stalled() && !noPowerListed(stuck)) {
            rows.add(row(job.key(), job.amount(), ScreenRows.BAD,
                    Component.translatable(StuckReason.NO_POWER.translationKey())));
        }
        for (Object2LongMap.Entry<KindKey<?>> entry : run.missing().object2LongEntrySet()) {
            rows.add(row(consumer(job, entry.getKey()), -1, ScreenRows.WARN,
                    waitingFor(entry.getKey(), entry.getLongValue())));
        }
        for (Object2LongMap.Entry<KindKey<?>> entry : run.need().object2LongEntrySet()) {
            if (!run.missing().containsKey(entry.getKey())) {
                rows.add(row(consumer(job, entry.getKey()), -1, ScreenRows.WARN,
                        waitingFor(entry.getKey(), entry.getLongValue())));
            }
        }
        if (rows.isEmpty()) {
            rows.add(ScreenRows.Row.of(ScreenRows.GOOD, Component.translatable(CraftingTexts.NO_BLOCKERS),
                    Component.empty()));
        }
        return rows;
    }

    private static boolean noPowerListed(List<RequestPayloads.Stuck> stuck) {
        for (int i = 0; i < stuck.size(); i++) {
            if (stuck.get(i).reason() == StuckReason.NO_POWER) {
                return true;
            }
        }
        return false;
    }

    private static List<ScreenRows.Row> steps(CraftingJob job, @Nullable JobRun run, boolean queued,
            List<RequestPayloads.Stuck> stuck) {
        List<CraftingJob.Step> steps = job.steps();
        List<ScreenRows.Row> rows = new ArrayList<>(steps.size());
        // The steps are stored root first; the last ones run first, so list them from the end.
        for (int i = steps.size() - 1; i >= 0; i--) {
            CraftingJob.Step step = steps.get(i);
            if (step.crafts() <= 0) {
                continue;
            }
            long crafts = step.crafts();
            long done = crafts - CraftingFeed.left(job, run, i);
            Component text = Component.translatable(CraftingTexts.ROW, JobToastPayload.name(step.key()),
                    AmountFormat.compact(step.toCraft()));
            ScreenRows.Row row;
            if (done >= crafts) {
                row = ScreenRows.Row.of(ScreenRows.GOOD, text,
                        Component.translatable(CraftingTexts.STEP_DONE, done, crafts));
            } else if (run == null || queued) {
                row = waiting(text, done, crafts, ScreenRows.WARN, Component.translatable(CraftingTexts.NEEDS_CPU));
            } else {
                row = unfinished(job, run, stuck, i, text, done, crafts);
            }
            row = row.withFill(ScreenRows.perMille(done, crafts));
            rows.add(step.key().key() instanceof ItemKey item ? row.withIcon(item.item()) : row);
        }
        if (rows.isEmpty()) {
            rows.add(
                    ScreenRows.Row.of(ScreenRows.DIM, Component.translatable(CraftingTexts.NO_JOB), Component.empty()));
        }
        return rows;
    }

    /** The row of unfinished step {@code index} of a job that has a CPU. */
    private static ScreenRows.Row unfinished(CraftingJob job, JobRun run, List<RequestPayloads.Stuck> stuck, int index,
            Component text, long done, long crafts) {
        CraftingJob.Step step = job.steps().get(index);
        for (int i = 0; i < stuck.size(); i++) {
            RequestPayloads.Stuck one = stuck.get(i);
            if (StorageKeys.of(one.key()).equals(step.key())) {
                return waiting(text, done, crafts, one.reason().lock() ? ScreenRows.WARN : ScreenRows.BAD,
                        Component.translatable(one.reason().translationKey()));
            }
        }
        if (run.stalled()) {
            return waiting(text, done, crafts, ScreenRows.BAD,
                    Component.translatable(StuckReason.NO_POWER.translationKey()));
        }
        for (int j = index + 1; j < index + step.size(); j++) {
            CraftingJob.Step child = job.steps().get(j);
            if (child.parent() != index) {
                continue;
            }
            long lacking = Math.max(run.missing().getLong(child.key()), run.need().getLong(child.key()));
            if (lacking > 0) {
                return waiting(text, done, crafts, ScreenRows.WARN, waitingFor(child.key(), lacking));
            }
        }
        if (run.inflight(index) > 0) {
            return ScreenRows.Row.of(ScreenRows.GOOD, text,
                    Component.translatable(CraftingTexts.STEP_RUNNING, done, crafts));
        }
        return ScreenRows.Row.of(ScreenRows.DIM, text,
                Component.translatable(CraftingTexts.STEP_WAITING, done, crafts));
    }

    private static ScreenRows.Row waiting(Component text, long done, long crafts, int tone, Component reason) {
        return ScreenRows.Row.of(tone, text,
                Component.translatable(CraftingTexts.STEP_WAITING_FOR, done, crafts, reason));
    }

    private static Component waitingFor(KindKey<?> key, long amount) {
        return Component.translatable(CraftingTexts.WAITING_FOR, AmountFormat.compact(amount),
                JobToastPayload.name(key));
    }

    /** What {@code key}'s step is still owed: its crafts' output less what came back; -1 for no unfinished step. */
    private static long remaining(CraftingJob job, JobRun run, KindKey<?> key) {
        for (int i = 0; i < job.steps().size(); i++) {
            CraftingJob.Step step = job.steps().get(i);
            if (step.key().equals(key) && step.toCraft() > run.received(i)) {
                return step.toCraft() - run.received(i);
            }
        }
        return -1;
    }

    /** What needs {@code key}: the product of the first step that takes it as an ingredient, else the job's item. */
    private static KindKey<?> consumer(CraftingJob job, KindKey<?> key) {
        List<CraftingJob.Step> steps = job.steps();
        for (int i = 0; i < steps.size(); i++) {
            CraftingJob.Step step = steps.get(i);
            if (step.parent() >= 0 && step.key().equals(key)) {
                return steps.get(step.parent()).key();
            }
        }
        return job.key();
    }

    /** A row about {@code key}, with {@code amount} behind its name when it is not negative. */
    private static ScreenRows.Row row(KindKey<?> key, long amount, int tone, Component note) {
        Component name = JobToastPayload.name(key);
        ScreenRows.Row row = ScreenRows.Row.of(tone,
                amount < 0 ? name : Component.translatable(CraftingTexts.ROW, name, AmountFormat.compact(amount)),
                note);
        return key.key() instanceof ItemKey item ? row.withIcon(item.item()) : row;
    }
}
