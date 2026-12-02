package dev.silencebound.maxtech.storage.api.crafting;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import org.jetbrains.annotations.ApiStatus;

/**
 * Something on a storage network that runs {@link Recipe}s from the network's Recipe Book: an interface facing a
 * machine, a Crafter. Workers of the same {@link WorkerType} form a group; a crafting step goes to the group of its
 * recipe's worker type, idle workers first, then the least busy ({@link #inFlight()} against {@link #parallel()}), and
 * stuck workers are skipped.
 *
 * <p>
 * Outputs need no callback: whatever the worker pulls from its machine, or a machine pushes into an interface, enters
 * the network, and running jobs count it against what they expect.
 *
 * <p>
 * Server thread only, never per tick. The network reads {@link #status()} when it dispatches and when the worker's
 * device reports a change, never by polling.
 * <p>
 * Experimental (Storage 0.12.0): replaces the pattern provider api; may change in any Storage minor version, also after
 * 1.0.
 */
@ApiStatus.Experimental
public interface Worker {
    /** What a worker is doing, as the CPU view and displays show it. */
    enum Status {
        /** Has nothing in flight and can take work. */
        IDLE,
        /** Has crafts in flight. */
        BUSY,
        /** Cannot go on: its machine is gone, full or refuses an input. Dispatch skips it. */
        STUCK
    }

    /**
     * Whether this worker runs recipes of {@code type}. A worker can match several types (an interface facing a furnace
     * matches the furnace block, smelting and its group label). Allocation-free.
     */
    boolean runs(WorkerType type);

    /** What it is doing now. */
    Status status();

    /** How many crafts it runs at once; at least 1. */
    int parallel();

    /** How many crafts it runs now; 0 when idle. */
    int inFlight();

    /**
     * Whether it can take a batch of {@code recipe} now: it runs the recipe's worker type, is not stuck and its machine
     * accepts input (in a blocking mode, also that mode's condition).
     */
    boolean canAccept(Recipe recipe);

    /**
     * Hands over the inputs for {@code crafts} crafts of {@code recipe}. All or nothing: either the worker takes every
     * input and returns true, or takes nothing and returns false, so the caller keeps the inputs. For a
     * {@link WorkerType.Generator generator} recipe the map is empty and the call orders {@code crafts} times the
     * recipe's outputs.
     *
     * @param inputs
     *            the resolved key for each input with its total amount for all crafts, never energy or an unknown
     *            resource; the caller owns the map
     */
    boolean push(Recipe recipe, int crafts, Object2LongMap<StoredKey<?>> inputs);
}
