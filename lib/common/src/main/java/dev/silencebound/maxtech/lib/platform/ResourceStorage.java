package dev.silencebound.maxtech.lib.platform;

// PLATFORM-LEAK: port moves are NeoForge transfer transactions (ADR-0002, ADR-0018).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * One block's storage of one resource type as Lib's transfer ports see it: on NeoForge a {@code TypeHandler} from the
 * type's {@code ResourceBridge}, with the same contract (indices with a key and an amount, insert and extract by key,
 * and whether changes roll back with the transaction). A handler that is not {@link #transactional()} changes at once;
 * its simulations change nothing. Server thread only.
 *
 * @param <K>
 *            the key type of the type
 */
public interface ResourceStorage<K> {
    /** Number of indices. */
    int size();

    /** The key at {@code index}, or null when it is empty or holds something unknown. */
    @Nullable
    K resourceAt(int index);

    /** The amount at {@code index}; 0 when empty. */
    long amountAt(int index);

    /** Inserts up to {@code amount} of {@code key}; returns what went in. */
    long insert(K key, long amount, TransactionContext transaction);

    /** Extracts up to {@code amount} of {@code key}; returns what came out. */
    long extract(K key, long amount, TransactionContext transaction);

    /** Whether {@link #insert} and {@link #extract} roll back with the transaction. */
    boolean transactional();

    /**
     * Whether {@link #simulateInsert} and {@link #simulateExtract} really simulate: true for a {@link #transactional()}
     * handler and one with simulate calls ({@code TypeHandler.Mode.SIMULATE_EXECUTE}), false for one that only executes
     * (its simulations return the amount asked as an upper bound).
     */
    default boolean simulates() {
        return transactional();
    }

    /** What {@link #insert} would take, changing nothing. */
    long simulateInsert(K key, long amount, TransactionContext transaction);

    /** What {@link #extract} would give, changing nothing. */
    long simulateExtract(K key, long amount, TransactionContext transaction);
}
