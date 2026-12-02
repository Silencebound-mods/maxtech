package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;

/**
 * How the workers of one worker type are doing, as the CPU view and displays show a step's group (recipe book PR 13):
 * "2 of 5 busy", and the stuck ones with their reason. Worked out from the workers' pushed statuses when a view builds
 * its rows after a status change, never on a timer. Immutable.
 *
 * @param busy
 *            workers with crafts in flight
 * @param total
 *            workers that run the type, stuck ones included
 * @param stuck
 *            the first {@link #MAX_STUCK} stuck workers with their reason
 */
public record WorkerCounts(int busy, int total, List<Stuck> stuck) {
    /** Most stuck workers one count names. */
    public static final int MAX_STUCK = 4;
    /** No worker runs the type. */
    public static final WorkerCounts NONE = new WorkerCounts(0, 0, List.of());

    /** One stuck worker: where it is and why. */
    public record Stuck(BlockPos pos, StuckReason reason) {
    }

    public WorkerCounts {
        stuck = List.copyOf(stuck);
    }

    /** Counts the workers of {@code network} and the networks linked to it that run {@code type}. */
    public static WorkerCounts of(NetworkState network, WorkerType type) {
        int[] counts = new int[2];
        List<Stuck> stuck = new ArrayList<>(0);
        add(network.recipes().workers(), type, counts, stuck);
        List<NetworkState> linked = network.linkedNetworks();
        for (int i = 0; i < linked.size(); i++) {
            add(linked.get(i).recipes().workers(), type, counts, stuck);
        }
        return counts[1] == 0 ? NONE : new WorkerCounts(counts[0], counts[1], stuck);
    }

    private static void add(List<Worker> workers, WorkerType type, int[] counts, List<Stuck> stuck) {
        for (int i = 0; i < workers.size(); i++) {
            Worker worker = workers.get(i);
            if (!worker.runs(type)) {
                continue;
            }
            counts[1]++;
            switch (worker.status()) {
                case BUSY -> counts[0]++;
                case STUCK -> {
                    if (stuck.size() < MAX_STUCK && worker instanceof WorkerPlace place) {
                        StuckReason reason = place.stuck();
                        if (reason != null) {
                            stuck.add(new Stuck(place.pos(), reason));
                        }
                    }
                }
                case IDLE -> {
                }
            }
        }
    }

    /** Whether some worker is stuck and none is busy: the group holds the step up. */
    public boolean holding() {
        return busy == 0 && !stuck.isEmpty();
    }
}
