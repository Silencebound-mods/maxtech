package dev.silencebound.maxtech.storage.display.crafting;

import dev.silencebound.maxtech.storage.crafting.client.PlanLayout;
import dev.silencebound.maxtech.storage.crafting.job.JobEstimate;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import java.util.ArrayList;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerCounts;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * The rows of the crafting CPUs display source, as pure logic over what {@link CpuFeed} read: the line mode has one row
 * per CPU (the item it makes, a bar, crafts done of total and the time left at the pace so far, or "idle"), the list
 * mode the steps with crafts in machines now across all CPUs, most in flight first, at most {@link #LIST_ROWS}. Any
 * thread.
 */
public final class CpuRows {
    /** Most steps the list mode sends; a wall shows as many of them as fit. */
    public static final int LIST_ROWS = 8;

    private CpuRows() {
    }

    /**
     * One CPU as the line mode shows it.
     *
     * @param number
     *            the CPU's place in the list, from 1
     * @param job
     *            what it makes, "Iron Ingot x64"; null when idle
     * @param crafts
     *            crafts the job runs in all
     * @param remaining
     *            crafts still to run
     * @param elapsed
     *            ticks since the CPU took the job; negative when unknown
     */
    public record Line(int number, @Nullable Component job, @Nullable Item icon, boolean conflict, long crafts,
            long remaining, boolean stalled, long elapsed) {
    }

    /**
     * One step of a running job, as the list mode ranks it.
     *
     * @param inFlight
     *            crafts in machines now
     * @param order
     *            the step's place in reading order (CPU, then step), the last tie-break
     * @param workers
     *            how the worker group of a Recipe Book step is doing, null for a pattern step
     */
    public record Step(Component name, @Nullable Item icon, long crafts, long remaining, long inFlight, int order,
            @Nullable WorkerCounts workers) {
        /** A pattern step, without a worker group. */
        public Step(Component name, @Nullable Item icon, long crafts, long remaining, long inFlight, int order) {
            this(name, icon, crafts, remaining, inFlight, order, null);
        }

        /** Whether the step is under way: crafts in machines, or its worker group stuck, and some still to run. */
        boolean active() {
            return remaining > 0 && (inFlight > 0 || (workers != null && workers.holding()));
        }
    }

    /** The line mode: one row per CPU, in the given order. */
    public static ScreenRows lines(List<Line> cpus) {
        Component title = Component.translatable(CraftingTexts.CPU_TITLE);
        if (cpus.isEmpty()) {
            return new ScreenRows(title, Component.empty(), ScreenRows.NO_FILL, List.of(ScreenRows.Row
                    .of(ScreenRows.DIM, Component.translatable(CraftingTexts.CPU_NONE), Component.empty())));
        }
        List<ScreenRows.Row> rows = new ArrayList<>(Math.min(cpus.size(), ScreenRows.MAX_ROWS));
        int busy = 0;
        for (int i = 0; i < cpus.size() && rows.size() < ScreenRows.MAX_ROWS; i++) {
            Line cpu = cpus.get(i);
            if (cpu.job() != null) {
                busy++;
            }
            rows.add(line(cpu));
        }
        return new ScreenRows(title, Component.translatable(CraftingTexts.CPU_STATUS, busy, cpus.size()),
                ScreenRows.NO_FILL, rows);
    }

    /** The row of one CPU. */
    public static ScreenRows.Row line(Line cpu) {
        Component job = cpu.job();
        if (job == null) {
            Component name = Component.translatable(CraftingTexts.CPU_NAME, cpu.number());
            return cpu.conflict()
                    ? ScreenRows.Row.of(ScreenRows.BAD, name, Component.translatable(CraftingTexts.CPU_CONFLICT))
                    : ScreenRows.Row.of(ScreenRows.DIM, name, Component.translatable(CraftingTexts.CPU_IDLE));
        }
        long done = Math.max(0, cpu.crafts() - cpu.remaining());
        Component note;
        int tone = ScreenRows.GOOD;
        if (cpu.stalled()) {
            tone = ScreenRows.WARN;
            note = Component.translatable(CraftingTexts.CPU_COUNT_NO_POWER, done, cpu.crafts());
        } else {
            long left = JobEstimate.ticksLeft(cpu.elapsed(), cpu.crafts(), done);
            note = left > 0 && left != JobEstimate.UNKNOWN
                    ? Component.translatable(CraftingTexts.CPU_COUNT_LEFT, done, cpu.crafts(),
                            PlanLayout.duration(left))
                    : Component.translatable(CraftingTexts.CPU_COUNT, done, cpu.crafts());
        }
        ScreenRows.Row row = ScreenRows.Row.of(tone, job, note).withFill(ScreenRows.perMille(done, cpu.crafts()));
        return cpu.icon() == null ? row : row.withIcon(cpu.icon());
    }

    private static int tone(Step step) {
        WorkerCounts workers = step.workers();
        return workers != null && workers.holding() ? ScreenRows.WARN : ScreenRows.GOOD;
    }

    /** "3/8, 2 running", or with a worker group "3/8, 2 of 5 busy", and its first stuck reason while it holds. */
    static Component note(Step step, long done) {
        WorkerCounts workers = step.workers();
        if (workers == null) {
            return Component.translatable(CraftingTexts.CPU_STEP, done, step.crafts(), step.inFlight());
        }
        if (workers.holding()) {
            return Component.translatable(CraftingTexts.CPU_STEP_STUCK, done, step.crafts(),
                    Component.translatable(workers.stuck().getFirst().reason().translationKey()));
        }
        return Component.translatable(CraftingTexts.CPU_STEP_WORKERS, done, step.crafts(), workers.busy(),
                workers.total());
    }

    /**
     * The list mode: the active steps of {@code steps}, most crafts in flight first, then most crafts still to run,
     * then in reading order; the first {@link #LIST_ROWS} become rows.
     */
    public static ScreenRows list(List<Step> steps) {
        Component title = Component.translatable(CraftingTexts.CPU_LIST_TITLE);
        List<Step> active = new ArrayList<>(steps.size());
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).active()) {
                active.add(steps.get(i));
            }
        }
        if (active.isEmpty()) {
            return new ScreenRows(title, Component.empty(), ScreenRows.NO_FILL, List.of(ScreenRows.Row
                    .of(ScreenRows.DIM, Component.translatable(CraftingTexts.CPU_LIST_NONE), Component.empty())));
        }
        active.sort((a, b) -> {
            int byFlight = Long.compare(b.inFlight(), a.inFlight());
            if (byFlight != 0) {
                return byFlight;
            }
            int byLeft = Long.compare(b.remaining(), a.remaining());
            return byLeft != 0 ? byLeft : Integer.compare(a.order(), b.order());
        });
        int shown = Math.min(active.size(), LIST_ROWS);
        List<ScreenRows.Row> rows = new ArrayList<>(shown);
        for (int i = 0; i < shown; i++) {
            Step step = active.get(i);
            long done = Math.max(0, step.crafts() - step.remaining());
            ScreenRows.Row row = ScreenRows.Row.of(tone(step), step.name(), note(step, done))
                    .withFill(ScreenRows.perMille(done, step.crafts()));
            rows.add(step.icon() == null ? row : row.withIcon(step.icon()));
        }
        Component status = active.size() > shown
                ? Component.translatable(CraftingTexts.CPU_LIST_STATUS_TOP, shown, active.size())
                : Component.translatable(CraftingTexts.CPU_LIST_STATUS, active.size());
        return new ScreenRows(title, status, ScreenRows.NO_FILL, rows);
    }
}
