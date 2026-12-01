package dev.silencebound.maxtech.storage.crafting.cpu;

import dev.silencebound.maxtech.storage.MaxtechStorage;

/**
 * The state chip of one step in a crafting CPU's progress view, from the job's progress, the crafts in flight, the
 * stuck providers and the missing items. A folded node of the tree shows the worst state below it ({@link #worse}).
 */
public enum CpuNodeState {
    /** A leaf the job takes from storage. */
    STORED("stored", "Stored", 0),
    /** Every craft of the step came back. */
    DONE("done", "Done", 0),
    /** Nothing sent yet: it waits for its inputs or a lane. */
    QUEUED("queued", "Queued", 1),
    /** Crafts are in machines. */
    RUNNING("running", "Running", 2),
    /** Held up: a provider reports why, an input is missing or the CPU has no power. */
    WAITING("waiting", "Waiting", 3);

    private final String name;
    private final String english;
    private final int rank;

    CpuNodeState(String name, String english, int rank) {
        this.name = name;
        this.english = english;
        this.rank = rank;
    }

    public String translationKey() {
        return "gui." + MaxtechStorage.MOD_ID + ".crafting_cpu.state." + name;
    }

    String english() {
        return english;
    }

    /** The one of {@code this} and {@code other} a folded node shows: waiting first, then running, then queued. */
    public CpuNodeState worse(CpuNodeState other) {
        return other.rank > rank ? other : this;
    }

    /**
     * The state of a step that crafts {@code total} crafts, has {@code remaining} left ({@code -1} before progress
     * arrived) and {@code inFlight} in machines; {@code held} when a provider, a missing input or power holds it up. A
     * step without crafts is a leaf taken from storage, waiting when it is {@code held} (missing).
     */
    public static CpuNodeState of(long total, long remaining, long inFlight, boolean held) {
        if (total <= 0) {
            return held ? WAITING : STORED;
        }
        if (remaining == 0) {
            return DONE;
        }
        if (held) {
            return WAITING;
        }
        return inFlight > 0 ? RUNNING : QUEUED;
    }
}
