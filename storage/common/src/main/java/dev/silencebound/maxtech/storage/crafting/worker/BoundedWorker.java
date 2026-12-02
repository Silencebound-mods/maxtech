package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.storage.api.crafting.Worker;

/**
 * A worker that takes at most a fixed number of crafts at a time (the Crafter): {@link WorkerDispatch} cuts a share
 * down to {@link #room()} instead of offering more and halving after the refusal. Server thread.
 */
public interface BoundedWorker extends Worker {
    /** Crafts it takes now: its {@link #parallel()} less what is in flight, never below 0. */
    int room();
}
