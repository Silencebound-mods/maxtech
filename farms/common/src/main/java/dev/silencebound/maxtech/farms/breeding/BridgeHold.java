package dev.silencebound.maxtech.farms.breeding;

import org.jspecify.annotations.Nullable;

/**
 * Which Gene Bridge breeds from a parent block now, if any: one bridge at a time, so a parent between two bridges
 * serves them in turn. Not saved: a bridge running after a load takes the hold again on its next step. Server thread
 * only.
 */
public final class BridgeHold {
    private @Nullable GeneBridgeBlockEntity holder;

    /** Whether a bridge that still exists breeds from the parent: the parent pauses. */
    public boolean held() {
        GeneBridgeBlockEntity current = holder;
        return current != null && !current.isRemoved();
    }

    /** Whether {@code bridge} may take the hold: nobody holds it, {@code bridge} does, or its holder is gone. */
    boolean freeFor(GeneBridgeBlockEntity bridge) {
        GeneBridgeBlockEntity current = holder;
        return current == null || current == bridge || current.isRemoved();
    }

    /** {@code bridge} takes the hold; whether it changed hands (the caller tells the parent). */
    boolean take(GeneBridgeBlockEntity bridge) {
        if (holder == bridge) {
            return false;
        }
        holder = bridge;
        return true;
    }

    /** {@code bridge} lets go of the hold if it has it; whether it did. */
    boolean release(GeneBridgeBlockEntity bridge) {
        if (holder != bridge) {
            return false;
        }
        holder = null;
        return true;
    }
}
