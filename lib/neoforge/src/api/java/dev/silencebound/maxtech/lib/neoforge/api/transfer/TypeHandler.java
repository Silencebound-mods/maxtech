package dev.silencebound.maxtech.lib.neoforge.api.transfer;

import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import java.util.Optional;
import org.jetbrains.annotations.ApiStatus;

/**
 * One block's storage of one resource type as a transfer port sees it, from a {@link ResourceBridge}: indices holding a
 * resource and an amount in the type's unit, and inserting and extracting by key. Amounts are {@code long}; a handler
 * whose own amounts are smaller saturates them.
 * <p>
 * A {@link #transactional()} handler journals its changes in the given transaction, like NeoForge's
 * {@code ResourceHandler}. One that is not (a mod with simulate/execute calls, such as Mekanism's chemicals) changes at
 * once and ignores the transaction; Lib's ports never move between two such handlers, and touch one such side last:
 * they simulate it, move on the transactional side in a nested transaction, carry out the foreign side, and keep only
 * what it took before committing. The foreign execute must be the last step before the root commit: nothing that can
 * fail or roll back may run between it and the commit, since it cannot be undone. {@link #mode()} says which of these a
 * handler is; {@link SimulatingTypeHandler} adapts a mod's simulate/execute handler. Server thread only.
 *
 * @param <K>
 *            the key type of the type
 */
@ApiStatus.Experimental
public interface TypeHandler<K> {
    /** Number of indices. */
    int size();

    /** The resource at {@code index}, or empty when the index is empty or the handler holds something unknown there. */
    Optional<K> resourceAt(int index);

    /** The amount at {@code index}; 0 when empty. */
    long amountAt(int index);

    /** Inserts up to {@code amount} of {@code key} wherever the handler places it; returns what went in. */
    long insert(K key, long amount, TransactionContext transaction);

    /** Extracts up to {@code amount} of {@code key} from wherever the handler holds it; returns what came out. */
    long extract(K key, long amount, TransactionContext transaction);

    /** Whether {@link #insert} and {@link #extract} roll back with the transaction. */
    boolean transactional();

    /**
     * What the handler can do to keep a move exact. The default is {@link Mode#TRANSACTIONAL} for a
     * {@link #transactional()} handler and {@link Mode#EXECUTE_ONLY} otherwise, matching the default simulate methods;
     * a handler that is not transactional and overrides them with real simulations says {@link Mode#SIMULATE_EXECUTE}.
     */
    default Mode mode() {
        return transactional() ? Mode.TRANSACTIONAL : Mode.EXECUTE_ONLY;
    }

    /**
     * What {@link #insert} would take, changing nothing. The default inserts in a nested transaction and rolls it back
     * for a {@link #transactional()} handler; for one that is not, it changes nothing and returns {@code amount} (at
     * least 0) as an upper bound, as an {@link Mode#EXECUTE_ONLY} handler does. A handler that can simulate overrides
     * it.
     */
    default long simulateInsert(K key, long amount, TransactionContext transaction) {
        if (!transactional()) {
            return Math.max(0, amount);
        }
        try (Transaction nested = Transaction.open(transaction)) {
            return insert(key, amount, nested);
        }
    }

    /** What {@link #extract} would give, changing nothing; like {@link #simulateInsert}. */
    default long simulateExtract(K key, long amount, TransactionContext transaction) {
        if (!transactional()) {
            return Math.max(0, amount);
        }
        try (Transaction nested = Transaction.open(transaction)) {
            return extract(key, amount, nested);
        }
    }

    /**
     * What a handler can do to keep a move from losing or making resources. Lib's ports move between two handlers only
     * when at least one is {@link #TRANSACTIONAL}, and touch the other one last.
     */
    enum Mode {
        /** Changes are journalled in the transaction and roll back with it (NeoForge's {@code ResourceHandler}). */
        TRANSACTIONAL,
        /**
         * Changes happen at once; a simulation says what an execute would do and changes nothing. A simulation that
         * promises more than the execute then does costs nothing: only what the execute moved counts.
         */
        SIMULATE_EXECUTE,
        /**
         * Changes happen at once and there is no simulation: the simulate methods return the amount asked as an upper
         * bound, and only what the execute moved counts.
         */
        EXECUTE_ONLY
    }
}
