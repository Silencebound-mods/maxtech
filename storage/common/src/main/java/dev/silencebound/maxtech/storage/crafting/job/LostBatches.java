package dev.silencebound.maxtech.storage.crafting.job;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternReturns;
import dev.silencebound.maxtech.storage.crafting.plan.PlanTree;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/**
 * Retrying a batch a worker lost (recipe book, lost-batch follow-up of PR 5; owner decision 2026-12-02): a machine was
 * broken with the batch inside, or gave nothing back in time. The job counts the batch's crafts as not sent, so its
 * next run hands them to the group again; their inputs went with the machine, so the job takes them from storage again
 * (what storage lacks, the job waits for). The worker that lost it counts the loss and turns stuck after
 * {@code MachineWorker.MAX_LOST} in a row, so the group's other workers get the retries; with no worker left the step
 * waits. Server thread.
 */
public final class LostBatches {
    private LostBatches() {
    }

    /**
     * {@code crafts} crafts of step {@code step} of job {@code job} were lost. Nothing happens for a job that ended or
     * a step that no longer counts them (the job was cancelled, or already counted the outputs).
     */
    public static void lost(ServerLevel level, UUID job, int step, int crafts) {
        CraftingJob craftingJob = CraftingJobs.get(level).get(job);
        JobRun run = CraftingRuns.get(level).get(job);
        if (craftingJob == null || run == null || run.cancelling || crafts < 1 || step < 0
                || step >= craftingJob.steps().size()) {
            return;
        }
        CraftingJob.Step at = craftingJob.steps().get(step);
        if (!PlanTree.crafts(at.pattern()) || run.sent[step] <= 0) {
            return;
        }
        CraftingPattern pattern = craftingJob.patterns().get(at.pattern());
        long lost = Math.min(crafts, run.sent[step]);
        run.sent[step] -= lost;
        run.inflight[step] = Math.max(0, run.inflight[step] - JobDriver.saturated(lost, pattern.mainOutput().amount()));
        int child = step + 1;
        for (int n = 0; n < pattern.inputs().size(); n++) {
            PatternInput input = pattern.inputs().get(n);
            if (child >= step + at.size()) {
                break;
            }
            StoredKey<?> key = craftingJob.steps().get(child).key();
            if (PatternReturns.returned(pattern, n)) {
                // The tool went with the machine unless it came back already (then the CPU holds it): what no longer
                // comes back, the retry takes from storage again.
                long owed = Math.min(run.extras.getLong(key), input.amount());
                if (owed > 0) {
                    JobRun.subtract(run.extras, key, owed);
                    run.pull.addTo(key, owed);
                }
            } else {
                run.pull.addTo(key, JobDriver.saturated(input.amount(), lost));
                // Its remainders went too; the retry expects them again, so they must not count twice.
                StoredKey<?> remainder = JobDriver.remainderKey(pattern, key);
                if (remainder != null) {
                    JobRun.subtract(run.extras, remainder,
                            JobDriver.remainderAmount(pattern, key, input.amount(), lost));
                }
            }
            child += craftingJob.steps().get(child).size();
        }
        run.changed();
        Runnable wake = run.wake;
        if (wake != null) {
            wake.run();
        }
    }
}
