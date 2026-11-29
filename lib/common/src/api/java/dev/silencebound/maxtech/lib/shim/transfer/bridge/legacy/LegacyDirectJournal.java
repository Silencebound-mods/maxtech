package dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.SnapshotJournal;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.slf4j.Logger;

/**
 * Moves on {@link LegacyDirect} handlers made by a caller that runs inside someone else's transaction and so cannot
 * move the 1.21.1 side last (Storage's storage bus, a provider of its network): each move happens at once and counts
 * exactly what the handler really moved, and when its transaction rolls back the journal does the opposite for exactly
 * that amount, newest first. Nothing is promised and applied on commit (unlike {@link LegacyLedger}), so a commit
 * cannot fail; only a rollback can, when the handler refuses the opposite move (an insert-only slot, a void, a ledger
 * move pending on the same inventory): then the difference is logged, as more in the handler than before (an undone
 * insert) or as lost (an undone extract). Moves of committed roots are forgotten. Allocates only to grow its log.
 * Server thread only.
 */
public final class LegacyDirectJournal extends SnapshotJournal<Integer> {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** The handler, resource and signed amount (more than 0 inserted, less than 0 extracted) of each move. */
    private final ObjectArrayList<LegacyDirect<?>> handlers = new ObjectArrayList<>();
    private final ObjectArrayList<Object> resources = new ObjectArrayList<>();
    private final IntArrayList amounts = new IntArrayList();
    /** Undone moves the handler did not take or give back in full, each logged. */
    private int shortUndos;

    /** Inserts up to {@code amount} into {@code handler} at once, undone if {@code transaction} rolls back. */
    public <R> int insert(LegacyDirect<R> handler, R resource, int amount, TransactionContext transaction) {
        int moved = amount <= 0 ? 0 : LegacyMath.clamp(handler.insertNow(resource, amount), amount);
        if (moved > 0) {
            record(handler, resource, moved, transaction);
        }
        return moved;
    }

    /** Extracts up to {@code amount} from {@code handler} at once, undone if {@code transaction} rolls back. */
    public <R> int extract(LegacyDirect<R> handler, R resource, int amount, TransactionContext transaction) {
        int moved = amount <= 0 ? 0 : LegacyMath.clamp(handler.extractNow(resource, amount), amount);
        if (moved > 0) {
            record(handler, resource, -moved, transaction);
        }
        return moved;
    }

    private void record(LegacyDirect<?> handler, Object resource, int signed, TransactionContext transaction) {
        updateSnapshots(transaction);
        handlers.add(handler);
        resources.add(resource);
        amounts.add(signed);
    }

    /** {@return how many undone moves came up short (each logged); tests read it} */
    public int shortUndos() {
        return shortUndos;
    }

    /** {@return how many moves are kept for a rollback; tests read it} */
    public int pending() {
        return handlers.size();
    }

    @Override
    protected Integer createSnapshot() {
        return handlers.size();
    }

    @Override
    protected void revertToSnapshot(Integer mark) {
        for (int i = handlers.size() - 1; i >= mark; i--) {
            undo(handlers.get(i), resources.get(i), amounts.getInt(i));
        }
        handlers.size(mark);
        resources.size(mark);
        amounts.size(mark);
    }

    @SuppressWarnings("unchecked") // each entry's resource is of its handler's resource type
    private <R> void undo(LegacyDirect<R> handler, Object resource, int signed) {
        R what = (R) resource;
        if (signed > 0) {
            int back = LegacyMath.clamp(handler.extractNow(what, signed), signed);
            if (back < signed) {
                shortUndos++;
                LOGGER.error("Rolled back a move of {} x {} into {}, which gave back only {}", signed, what, handler,
                        back);
            }
        } else {
            int back = LegacyMath.clamp(handler.insertNow(what, -signed), -signed);
            if (back < -signed) {
                shortUndos++;
                LOGGER.error("Rolled back a move of {} x {} out of {}, which took back only {}; {} lost", -signed, what,
                        handler, back, -signed - back);
            }
        }
    }

    /** The moves stay done; a root opened from another journal's commit may have moved since, so only outside one. */
    @Override
    protected void onRootCommit(Integer originalState) {
        if (!isInTransaction()) {
            handlers.clear();
            resources.clear();
            amounts.clear();
        }
    }
}
