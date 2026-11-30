package dev.silencebound.maxtech.lib.neoforge.api.transfer;

import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import java.util.Optional;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A {@link KindHandler} over a mod's handler that has no transactions, only calls with a simulate flag (Mekanism's
 * chemical handler, Ars Nouveau's source, Thaumaturge's essentia storage) or only executing calls. It is never
 * {@link #transactional()}, so Lib's ports move through it foreign side last and count only what its execute moved; a
 * simulation that promises more than the execute does loses nothing.
 * <p>
 * Every amount is clamped: requests to {@code [0, limit]} before they reach the handler, answers to
 * {@code [0, request]}, and reported amounts to {@code [0, limit]}. Use {@link #INT_LIMIT} for a handler with
 * {@code int} amounts, which would otherwise overflow on a cast. A null key at an index reads as empty.
 * <p>
 * Server thread only, like the handler it wraps. Reading the same key again allocates nothing.
 *
 * @param <K>
 *            the key type of the kind
 * @param <H>
 *            the wrapped handler's type
 */
@ApiStatus.Experimental
public final class SimulatingKindHandler<K, H> implements KindHandler<K> {
    /** The limit for a handler whose amounts are {@code int}. */
    public static final long INT_LIMIT = Integer.MAX_VALUE;

    private final H handler;
    private final Access<K, H> access;
    private final Mode mode;
    private final long limit;
    private @Nullable K lastKey;
    private Optional<K> lastRead = Optional.empty();

    private SimulatingKindHandler(H handler, Access<K, H> access, Mode mode, long limit) {
        check(mode, limit);
        this.handler = handler;
        this.access = access;
        this.mode = mode;
        this.limit = limit;
    }

    /**
     * Wraps {@code handler}.
     *
     * @param mode
     *            {@link Mode#SIMULATE_EXECUTE} when the handler's simulations change nothing, {@link Mode#EXECUTE_ONLY}
     *            when it has none (then {@link Access}'s calls only ever get {@code simulate == false}); never
     *            {@link Mode#TRANSACTIONAL}, which throws {@link IllegalArgumentException}
     * @param limit
     *            the largest amount asked of or reported by the handler; not positive throws
     *            {@link IllegalArgumentException}
     */
    public static <K, H> SimulatingKindHandler<K, H> of(H handler, Access<K, H> access, Mode mode, long limit) {
        return new SimulatingKindHandler<>(handler, access, mode, limit);
    }

    static void check(Mode mode, long limit) {
        if (mode == Mode.TRANSACTIONAL) {
            throw new IllegalArgumentException("A simulating handler cannot be transactional");
        }
        if (limit <= 0) {
            throw new IllegalArgumentException("The amount limit must be positive: " + limit);
        }
    }

    /** The wrapped handler. */
    public H handler() {
        return handler;
    }

    @Override
    public int size() {
        return Math.max(0, access.size(handler));
    }

    @Override
    public Optional<K> resourceAt(int index) {
        K key = access.resourceAt(handler, index);
        if (key == null) {
            return Optional.empty();
        }
        if (!key.equals(lastKey)) {
            lastKey = key;
            lastRead = Optional.of(key);
        }
        return lastRead;
    }

    @Override
    public long amountAt(int index) {
        return clamp(access.amountAt(handler, index), limit);
    }

    @Override
    public long insert(K key, long amount, TransactionContext transaction) {
        long asked = clamp(amount, limit);
        return asked == 0 ? 0 : clamp(access.insert(handler, key, asked, false), asked);
    }

    @Override
    public long extract(K key, long amount, TransactionContext transaction) {
        long asked = clamp(amount, limit);
        return asked == 0 ? 0 : clamp(access.extract(handler, key, asked, false), asked);
    }

    @Override
    public boolean transactional() {
        return false;
    }

    @Override
    public Mode mode() {
        return mode;
    }

    @Override
    public long simulateInsert(K key, long amount, TransactionContext transaction) {
        long asked = clamp(amount, limit);
        if (asked == 0 || mode == Mode.EXECUTE_ONLY) {
            return asked;
        }
        return clamp(access.insert(handler, key, asked, true), asked);
    }

    @Override
    public long simulateExtract(K key, long amount, TransactionContext transaction) {
        long asked = clamp(amount, limit);
        if (asked == 0 || mode == Mode.EXECUTE_ONLY) {
            return asked;
        }
        return clamp(access.extract(handler, key, asked, true), asked);
    }

    private static long clamp(long amount, long max) {
        return amount <= 0 ? 0 : Math.min(amount, max);
    }

    /**
     * How to reach one mod's handler type. One stateless instance per kind serves every handler, so wrapping a handler
     * makes no lambdas. Amounts passed in are positive and within the limit; answers outside {@code [0, amount]} are
     * clamped.
     *
     * @param <K>
     *            the key type of the kind
     * @param <H>
     *            the handler type
     */
    public interface Access<K, H> {
        /** Number of indices (tanks, slots, aspects held). */
        int size(H handler);

        /** The key at {@code index}, or null when it is empty or holds nothing of the kind. */
        @Nullable
        K resourceAt(H handler, int index);

        /** The amount at {@code index}; 0 when empty. */
        long amountAt(H handler, int index);

        /** Inserts up to {@code amount} of {@code key}, or only says what would go in when {@code simulate}. */
        long insert(H handler, K key, long amount, boolean simulate);

        /** Extracts up to {@code amount} of {@code key}, or only says what would come out when {@code simulate}. */
        long extract(H handler, K key, long amount, boolean simulate);
    }
}
