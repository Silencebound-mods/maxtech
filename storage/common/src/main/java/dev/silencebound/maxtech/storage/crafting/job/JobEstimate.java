package dev.silencebound.maxtech.storage.crafting.job;

/**
 * The CPU view's rough time left for a job: the crafts still to run at the pace of the crafts done so far. Approximate
 * by nature (steps differ in speed, machines wait), so screens mark it as such. Pure arithmetic, any thread.
 */
public final class JobEstimate {
    /** No estimate: nothing done yet, or the start time is unknown. */
    public static final long UNKNOWN = -1;

    private JobEstimate() {
    }

    /**
     * Ticks left for a job that ran {@code elapsed} ticks and finished {@code done} of its {@code total} crafts: 0 when
     * all are done, {@link #UNKNOWN} when the elapsed time is unknown (negative) or no craft finished yet. Never
     * overflows; a huge result is capped at {@code Long.MAX_VALUE}.
     */
    public static long ticksLeft(long elapsed, long total, long done) {
        if (total <= 0 || done >= total) {
            return 0;
        }
        if (elapsed < 0 || done <= 0) {
            return UNKNOWN;
        }
        double left = (double) elapsed * (total - done) / done;
        return left >= Long.MAX_VALUE ? Long.MAX_VALUE : (long) Math.ceil(left);
    }

    /**
     * Ticks since {@code startedAt} at game time {@code now}; -1 when the start is unknown ({@link JobRun#NO_TIME}).
     */
    public static long elapsed(long startedAt, long now) {
        return startedAt == JobRun.NO_TIME ? -1 : Math.max(0, now - startedAt);
    }
}
