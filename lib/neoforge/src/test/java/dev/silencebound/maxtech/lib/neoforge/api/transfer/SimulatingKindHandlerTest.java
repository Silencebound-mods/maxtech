package dev.silencebound.maxtech.lib.neoforge.api.transfer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * {@link SimulatingKindHandler} against lying {@link SimulatingKindHandler.Access}es: every answer is clamped to
 * {@code [0, asked]}, requests and reported amounts to the limit, and an execute-only handler never sees a simulation.
 * Also {@link KindHandler}'s defaults for a handler that is not transactional.
 */
class SimulatingKindHandlerTest {
    private static final String KEY = "glow";

    @Test
    void overReportingAnswersAreClampedToTheRequest() {
        Lying store = new Lying(500);
        store.answer = 10_000;
        KindHandler<String> handler = SimulatingKindHandler.of(store, store, KindHandler.Mode.SIMULATE_EXECUTE, 1000);
        try (Transaction root = Transaction.openRoot()) {
            assertEquals(40, handler.insert(KEY, 40, root));
            assertEquals(40, handler.extract(KEY, 40, root));
            assertEquals(40, handler.simulateInsert(KEY, 40, root));
            assertEquals(40, handler.simulateExtract(KEY, 40, root));
        }
    }

    @Test
    void negativeAndOverflowingAnswersAreClamped() {
        Lying store = new Lying(0);
        KindHandler<String> handler = SimulatingKindHandler.of(store, store, KindHandler.Mode.SIMULATE_EXECUTE,
                SimulatingKindHandler.INT_LIMIT);
        try (Transaction root = Transaction.openRoot()) {
            store.answer = -7;
            assertEquals(0, handler.insert(KEY, 40, root));
            assertEquals(0, handler.simulateExtract(KEY, 40, root));
            store.answer = Long.MAX_VALUE;
            assertEquals(Integer.MAX_VALUE, handler.insert(KEY, Long.MAX_VALUE, root));
            assertEquals(Integer.MAX_VALUE, store.lastAsked, "the request reaches the handler clamped to int");
            store.answer = Long.MIN_VALUE;
            assertEquals(0, handler.extract(KEY, Long.MAX_VALUE, root));
            store.calls = 0;
            store.answer = 5;
            assertEquals(0, handler.insert(KEY, -3, root), "a negative request moves nothing");
            assertEquals(0, store.calls, "nor reaches the handler");
        }
    }

    @Test
    void underReportingAnswersPassThrough() {
        Lying store = new Lying(0);
        store.answer = 3;
        KindHandler<String> handler = SimulatingKindHandler.of(store, store, KindHandler.Mode.SIMULATE_EXECUTE, 1000);
        try (Transaction root = Transaction.openRoot()) {
            assertEquals(3, handler.insert(KEY, 40, root));
            assertEquals(3, handler.extract(KEY, 40, root));
        }
    }

    @Test
    void reportedAmountsAreClampedToTheLimit() {
        Lying store = new Lying(Long.MAX_VALUE);
        KindHandler<String> handler = SimulatingKindHandler.of(store, store, KindHandler.Mode.SIMULATE_EXECUTE,
                1L << 42);
        assertEquals(1L << 42, handler.amountAt(0));
        store.held = -9;
        assertEquals(0, handler.amountAt(0));
        assertEquals(Optional.empty(), handler.resourceAt(0), "a null key reads as empty");
    }

    @Test
    void executeOnlyHandlerNeverSimulates() {
        Lying store = new Lying(0);
        store.refuseSimulations = true;
        store.answer = 25;
        KindHandler<String> handler = SimulatingKindHandler.of(store, store, KindHandler.Mode.EXECUTE_ONLY, 1000);
        try (Transaction root = Transaction.openRoot()) {
            assertEquals(40, handler.simulateInsert(KEY, 40, root), "an upper bound, the request");
            assertEquals(1000, handler.simulateExtract(KEY, 5000, root), "clamped to the limit");
            assertEquals(0, store.calls);
            assertEquals(25, handler.insert(KEY, 40, root));
            assertEquals(25, handler.extract(KEY, 40, root));
        }
        assertEquals(KindHandler.Mode.EXECUTE_ONLY, handler.mode());
    }

    @Test
    void transactionalModeAndBadLimitsAreRefused() {
        Lying store = new Lying(0);
        assertThrows(IllegalArgumentException.class,
                () -> SimulatingKindHandler.of(store, store, KindHandler.Mode.TRANSACTIONAL, 1000));
        assertThrows(IllegalArgumentException.class,
                () -> SimulatingKindHandler.of(store, store, KindHandler.Mode.SIMULATE_EXECUTE, 0));
    }

    @Test
    void plainNonTransactionalHandlerIsExecuteOnly() {
        Plain plain = new Plain();
        assertEquals(KindHandler.Mode.EXECUTE_ONLY, plain.mode());
        try (Transaction root = Transaction.openRoot()) {
            assertEquals(40, plain.simulateInsert(KEY, 40, root));
            assertEquals(0, plain.simulateExtract(KEY, -2, root));
        }
        assertEquals(0, plain.executes, "the default simulation executes nothing");
    }

    /** An access to itself whose every answer is {@link #answer}; it fails on a simulation when told to. */
    private static final class Lying implements SimulatingKindHandler.Access<String, Lying> {
        long held;
        long answer;
        long lastAsked;
        int calls;
        boolean refuseSimulations;

        Lying(long held) {
            this.held = held;
        }

        @Override
        public int size(Lying handler) {
            return 1;
        }

        @Override
        public @Nullable String resourceAt(Lying handler, int index) {
            return held > 0 ? KEY : null;
        }

        @Override
        public long amountAt(Lying handler, int index) {
            return held;
        }

        @Override
        public long insert(Lying handler, String key, long amount, boolean simulate) {
            return answer(amount, simulate);
        }

        @Override
        public long extract(Lying handler, String key, long amount, boolean simulate) {
            return answer(amount, simulate);
        }

        private long answer(long amount, boolean simulate) {
            assertTrue(!simulate || !refuseSimulations, "an execute-only handler was asked to simulate");
            calls++;
            lastAsked = amount;
            return answer;
        }
    }

    /** A handler without transactions that overrides nothing but what it must. */
    private static final class Plain implements KindHandler<String> {
        int executes;

        @Override
        public int size() {
            return 1;
        }

        @Override
        public Optional<String> resourceAt(int index) {
            return Optional.empty();
        }

        @Override
        public long amountAt(int index) {
            return 0;
        }

        @Override
        public long insert(String key, long amount, TransactionContext transaction) {
            executes++;
            return amount;
        }

        @Override
        public long extract(String key, long amount, TransactionContext transaction) {
            executes++;
            return amount;
        }

        @Override
        public boolean transactional() {
            return false;
        }
    }
}
