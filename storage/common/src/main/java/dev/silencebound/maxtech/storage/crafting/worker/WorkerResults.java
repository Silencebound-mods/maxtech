package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.crafting.provider.CraftingDeliveries;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.List;

/**
 * Lets go of workers in {@link BlockingMode#UNTIL_RESULT} (recipe book PR 5): a {@link CraftingDeliveries} listener
 * that hands every report of a key to the network's workers waiting for it. Reports come from a worker's own pulls and
 * from interfaces a machine pushes into, so either way lets go. Looks at the workers only while some worker waits at
 * all. Server thread.
 */
public final class WorkerResults implements CraftingDeliveries.Listener {
    public static final WorkerResults INSTANCE = new WorkerResults();

    private WorkerResults() {
    }

    @Override
    public boolean expects(NetworkState network, StoredKey<?> key) {
        if (!network.recipes().anyResultWaiting()) {
            return false;
        }
        List<Worker> workers = network.recipes().workers();
        for (int i = 0; i < workers.size(); i++) {
            if (workers.get(i) instanceof MachineWorker worker && worker.awaitsResult(key)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void delivered(NetworkState network, StoredKey<?> key, long amount) {
        if (!network.recipes().anyResultWaiting()) {
            return;
        }
        List<Worker> workers = network.recipes().workers();
        for (int i = 0; i < workers.size(); i++) {
            if (workers.get(i) instanceof MachineWorker worker) {
                worker.resultDelivered(key, amount);
            }
        }
    }
}
