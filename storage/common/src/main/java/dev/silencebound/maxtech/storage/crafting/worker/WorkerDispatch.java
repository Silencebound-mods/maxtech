package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternReturns;
import dev.silencebound.maxtech.storage.crafting.provider.DispatchSplit;
import dev.silencebound.maxtech.storage.crafting.provider.DispatchStrategy;
import dev.silencebound.maxtech.storage.network.NetworkState;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Sends a Recipe Book step to the group of its recipe's worker type (recipe book PR 5; replaces
 * {@code crafting.dispatchStrategy} for workers): every worker on the network that {@linkplain Worker#runs runs} the
 * type and can take the batch now, stuck ones skipped. Idle workers come first, then the least busy (crafts in flight
 * against parallel crafts), and the batch is spread with {@link DispatchSplit}'s levelling so each worker ends with
 * about the same load for its parallel crafts. A recipe with a returned input goes to one worker only, since the job
 * holds one of it. Each share is pushed whole; a refused share is halved until a push passes or one craft is refused,
 * and whatever is not handed over stays with the caller to try again later.
 *
 * <p>
 * Called by the job executor on its cadence, never per tick; server thread. Reuses its scratch arrays, so a dispatch
 * allocates nothing once they grew to the group's size, apart from what a push into a machine allocates.
 */
public final class WorkerDispatch {
    /** A load unit that divides evenly by every parallel count up to 16: ticks per craft = this / parallel. */
    private static final int TIME_SCALE = 720_720;
    private static final ObjectArrayList<Worker> GROUP = new ObjectArrayList<>();
    private static int[] load = new int[8];
    private static int[] ticks = new int[8];
    private static int[] shares = new int[8];
    private static final Object2LongOpenHashMap<StoredKey<?>> SHARE = new Object2LongOpenHashMap<>();
    /** The job and step of the dispatch running now, for workers that keep them with a batch; null outside one. */
    private static @Nullable UUID job;
    private static int step = -1;

    private WorkerDispatch() {
    }

    /**
     * The job whose step is being handed over now, or null outside a dispatch or for one without a job (a test). A
     * worker keeps it with the batch so it can tell the job when the batch is lost.
     */
    public static @Nullable UUID job() {
        return job;
    }

    /** The step of {@link #job()} being handed over now; -1 outside a dispatch. */
    public static int step() {
        return step;
    }

    /**
     * {@link #dispatch(NetworkState, Recipe, CraftingPattern, int, Object2LongMap)} for step {@code index} of
     * {@code job}.
     */
    public static int dispatch(NetworkState network, Recipe recipe, CraftingPattern pattern, int crafts,
            Object2LongMap<StoredKey<?>> inputs, UUID forJob, int index) {
        job = forJob;
        step = index;
        try {
            return dispatch(network, recipe, pattern, crafts, inputs);
        } finally {
            job = null;
            step = -1;
        }
    }

    /**
     * Hands up to {@code crafts} crafts of {@code recipe} to the workers of {@code network} that run it.
     *
     * @param pattern
     *            the pattern the job runs the recipe as
     * @param inputs
     *            the resolved inputs for all {@code crafts} crafts (key to amount); what was handed over is taken out
     *            of it, the rest stays for the caller
     * @return crafts handed over, 0 when no worker took any
     */
    public static int dispatch(NetworkState network, Recipe recipe, CraftingPattern pattern, int crafts,
            Object2LongMap<StoredKey<?>> inputs) {
        if (crafts < 1) {
            return 0;
        }
        int n = group(network.recipes().workers(), recipe);
        if (n == 0) {
            return 0;
        }
        try {
            if (PatternReturns.any(pattern)) {
                // A recipe with a returned input goes to one worker only, since the job holds one of it.
                n = 1;
            }
            grow(n);
            for (int i = 0; i < n; i++) {
                Worker worker = GROUP.get(i);
                load[i] = worker.inFlight();
                ticks[i] = TIME_SCALE / Math.max(1, Math.min(TIME_SCALE, worker.parallel()));
            }
            DispatchSplit.split(DispatchStrategy.FASTEST, crafts, n, load, ticks, shares);
            int sent = 0;
            for (int i = 0; i < n; i++) {
                int share = shares[i];
                if (GROUP.get(i) instanceof BoundedWorker bounded) {
                    // A Crafter takes only so many crafts at once; the rest waits for the next run.
                    share = Math.min(share, bounded.room());
                }
                while (share > 0) {
                    if (push(GROUP.get(i), recipe, pattern, share, inputs)) {
                        sent += share;
                        break;
                    }
                    share /= 2;
                }
            }
            return sent;
        } finally {
            GROUP.clear();
        }
    }

    /**
     * Whether some worker of {@code network} runs {@code recipe}'s worker type, though none took the batch: the job
     * then waits for a worker to free up instead of ending, since a worker wakes it when its status frees it.
     */
    public static boolean held(NetworkState network, Recipe recipe) {
        List<Worker> workers = network.recipes().workers();
        for (int i = 0; i < workers.size(); i++) {
            if (workers.get(i).runs(recipe.worker())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Fills {@link #GROUP} with the workers of {@code workers} that run {@code recipe} and can take it now, idle first,
     * then the least busy, registration order on ties; returns how many.
     */
    static int group(List<Worker> workers, Recipe recipe) {
        GROUP.clear();
        for (int i = 0; i < workers.size(); i++) {
            Worker worker = workers.get(i);
            if (worker.runs(recipe.worker()) && worker.status() != Worker.Status.STUCK && worker.canAccept(recipe)) {
                // Insertion sort: groups are small, and this keeps ties in registration order without a comparator.
                int at = GROUP.size();
                while (at > 0 && before(worker, GROUP.get(at - 1))) {
                    at--;
                }
                GROUP.add(at, worker);
            }
        }
        return GROUP.size();
    }

    /** Whether {@code a} comes strictly before {@code b}: idle first, then the lower share of its parallel crafts. */
    static boolean before(Worker a, Worker b) {
        boolean aIdle = a.status() == Worker.Status.IDLE;
        boolean bIdle = b.status() == Worker.Status.IDLE;
        if (aIdle != bIdle) {
            return aIdle;
        }
        return (long) a.inFlight() * Math.max(1, b.parallel()) < (long) b.inFlight() * Math.max(1, a.parallel());
    }

    private static void grow(int n) {
        if (load.length < n) {
            int size = Math.max(n, load.length * 2);
            load = new int[size];
            ticks = new int[size];
            shares = new int[size];
        }
    }

    /** Pushes {@code crafts} crafts with their share of {@code inputs}, taking the share out on success. */
    private static boolean push(Worker worker, Recipe recipe, CraftingPattern pattern, int crafts,
            Object2LongMap<StoredKey<?>> inputs) {
        StoredKey<?>[] keys = InputAssignment.assign(pattern, crafts, inputs);
        if (keys == null) {
            return false;
        }
        SHARE.clear();
        InputAssignment.share(pattern, crafts, keys, SHARE);
        if (!worker.push(recipe, crafts, SHARE)) {
            return false;
        }
        for (Object2LongMap.Entry<StoredKey<?>> entry : SHARE.object2LongEntrySet()) {
            long left = inputs.getLong(entry.getKey()) - entry.getLongValue();
            if (left > 0) {
                inputs.put(entry.getKey(), left);
            } else {
                inputs.removeLong(entry.getKey());
            }
        }
        return true;
    }
}
