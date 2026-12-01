package dev.silencebound.maxtech.lib.api.conduit.layer;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import org.jetbrains.annotations.ApiStatus;

/**
 * Where one use of the conduit layer takes its pieces from and puts back what it returns or digs out: the player's
 * inventory, or a {@link LayerSource}'s store such as a Storage network. Each call moves items at once and reports only
 * what really moved, so the layer never makes or loses items. Got for one use and dropped after it; server thread.
 */
@ApiStatus.Experimental
public interface LayerStore {
    /** How many of {@code item} {@link #take} could remove now; 0 when none. */
    long count(ItemKey item);

    /** Removes up to {@code amount} of {@code item}; returns how many were removed, 0 to {@code amount}. */
    int take(ItemKey item, int amount);

    /**
     * Adds up to {@code amount} of {@code item}; returns how many it took. The layer hands the rest to the player's
     * inventory, which drops what does not fit.
     */
    int give(ItemKey item, int amount);
}
