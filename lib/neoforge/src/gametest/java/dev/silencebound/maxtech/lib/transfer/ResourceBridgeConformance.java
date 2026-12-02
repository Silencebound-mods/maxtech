package dev.silencebound.maxtech.lib.transfer;

import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.lib.neoforge.transfer.BridgeLookup;
import dev.silencebound.maxtech.lib.platform.CachedBlockLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.SnapshotJournal;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import org.jspecify.annotations.Nullable;

/**
 * The rules every {@link ResourceBridge} must keep, checked against a real block through {@link ResourceMoves}, the
 * moves Lib's ports make. A kind's test places an empty storage block and calls {@link #check}; it fails on the first
 * broken rule:
 * <ol>
 * <li>the handler's {@link TypeHandler#mode()} agrees with {@link TypeHandler#transactional()};</li>
 * <li>moving in and out moves exactly what was asked;</li>
 * <li>a simulation says what the execute then does (handlers that can simulate);</li>
 * <li>a handler whose execute moves less than its simulation promised: only what moved counts, nothing is lost or
 * made;</li>
 * <li>a handler that refuses to take anything back (all inserts fail) loses nothing when it gives;</li>
 * <li>filling the block to the brim and emptying it: each move reports what really moved;</li>
 * <li>the block removed: the cache is told and finds nothing; the block back: it finds the new handler.</li>
 * </ol>
 * Lib's side is a transactional pool, as a port's own tanks are.
 */
public final class ResourceBridgeConformance {
    private ResourceBridgeConformance() {
    }

    /**
     * {@link #check(GameTestHelper, ResourceType, Object, BlockPos, Direction, Direction, Runnable, long)} on one side.
     */
    public static <K> void check(GameTestHelper helper, ResourceType<K> kind, K key, BlockPos pos, Direction side,
            Runnable place, long amount) {
        check(helper, kind, key, pos, side, side, place, amount);
    }

    /**
     * Checks {@code kind}'s bridge on the block {@code place} puts at {@code pos} (relative to the test), filled from
     * {@code inSide} and emptied from {@code outSide} (a machine's input and output faces); the block must start empty
     * and hold at least {@code amount} (4 or more) of {@code key}.
     */
    public static <K> void check(GameTestHelper helper, ResourceType<K> kind, K key, BlockPos pos, Direction inSide,
            Direction outSide, Runnable place, long amount) {
        BlockPos at = helper.absolutePos(pos);
        place.run();
        ResourceBridge<K> bridge = ResourceBridges.get(kind).orElse(null);
        helper.assertTrue(bridge != null, kind + " has no bridge");
        Objects.requireNonNull(bridge);
        BridgeLookup<K> lookup = new BridgeLookup<>(bridge);
        int[] invalidations = {0};
        CachedBlockLookup<ResourceStorage<K>> cache = lookup.cache(helper.getLevel(), at, inSide, () -> true,
                () -> invalidations[0]++);
        ResourceStorage<K> into = cache.find();
        ResourceStorage<K> from = lookup.cache(helper.getLevel(), at, outSide, () -> true, () -> {
        }).find();
        helper.assertTrue(into != null && from != null, "no handler on the placed block");
        Objects.requireNonNull(into);
        Objects.requireNonNull(from);
        TypeHandler<K> handler = bridge.cache(helper.getLevel(), at, inSide, () -> true, () -> {
        }).handler().orElseThrow();
        helper.assertTrue(handler.transactional() == (handler.mode() == TypeHandler.Mode.TRANSACTIONAL),
                "mode " + handler.mode() + " but transactional() is " + handler.transactional());
        helper.assertValueEqual(total(into, key), 0L, "the placed block starts empty");

        // 2. Exact moves both ways.
        Pool<K> own = new Pool<>(key, amount);
        helper.assertValueEqual(move(own, into, key, amount), amount, "moved into the block");
        helper.assertValueEqual(own.amount, 0L, "taken from Lib's side");
        helper.assertValueEqual(total(into, key), amount, "held by the block");

        // 3. A simulation matches the execute.
        if (handler.mode() != TypeHandler.Mode.EXECUTE_ONLY) {
            long half = amount / 2;
            long simulated;
            try (Transaction root = Transaction.openRoot()) {
                simulated = from.simulateExtract(key, half, root);
            }
            helper.assertValueEqual(total(into, key), amount, "a simulated extract changes nothing");
            long executed;
            try (Transaction root = Transaction.openRoot()) {
                executed = from.extract(key, half, root);
                root.commit();
            }
            helper.assertValueEqual(executed, half, "extracted");
            helper.assertValueEqual(simulated, executed, "extract as simulated");
            try (Transaction root = Transaction.openRoot()) {
                simulated = into.simulateInsert(key, executed, root);
            }
            helper.assertValueEqual(total(into, key), amount - executed, "a simulated insert changes nothing");
            long back;
            try (Transaction root = Transaction.openRoot()) {
                back = into.insert(key, executed, root);
                root.commit();
            }
            helper.assertValueEqual(back, executed, "inserted");
            helper.assertValueEqual(simulated, back, "insert as simulated");
            helper.assertValueEqual(total(into, key), amount, "held after simulate and execute");
        }
        helper.assertValueEqual(move(from, own, key, amount), amount, "moved out of the block");
        helper.assertValueEqual(own.amount, amount, "back on Lib's side");
        helper.assertValueEqual(total(into, key), 0L, "the block is empty");

        // 4. Executes that move half of what was simulated: only what moved counts.
        long in = move(own, new Halving<>(into, false), key, amount);
        helper.assertTrue(in > 0 && in < amount, "a halving block took " + in + " of " + amount);
        assertKept(helper, own, into, key, amount, "into a halving block");
        helper.assertValueEqual(total(into, key), in, "the halving block holds what moved");
        long out = move(new Halving<>(from, false), own, key, amount);
        // A transactional source that keeps giving less than asked is tried twice and then left alone (ResourceMoves);
        // one
        // that cannot roll back gives last, so what it gave always counts.
        boolean givesLast = !from.transactional();
        helper.assertTrue(out < in && (out > 0 || !givesLast), "a halving block gave " + out + " of " + in);
        assertKept(helper, own, into, key, amount, "out of a halving block");
        drain(helper, from, own, key, amount);

        // 5. A block that refuses everything put into it, give-backs included, and gives half: nothing lost.
        helper.assertValueEqual(move(own, into, key, amount), amount, "filled again");
        long given = move(new Halving<>(from, true), own, key, amount);
        helper.assertTrue(given > 0 || !givesLast, "a refusing block gave nothing");
        assertKept(helper, own, into, key, amount, "out of a refusing block");
        long ownBefore = own.amount;
        helper.assertValueEqual(move(own, new Halving<>(into, true), key, own.amount), 0L,
                "nothing goes into a refusing block");
        helper.assertValueEqual(own.amount, ownBefore, "Lib's side keeps what the refusing block did not take");
        assertKept(helper, own, into, key, amount, "into a refusing block");
        drain(helper, from, own, key, amount);

        // 6. Filled to the brim and emptied in large moves: every answer is what really moved.
        long large = 1_000_000;
        Pool<K> big = new Pool<>(key, large);
        for (int i = 0; i < 64; i++) {
            long before = total(into, key);
            long moved = move(big, into, key, large);
            helper.assertValueEqual(total(into, key) - before, moved,
                    "a large move into the block counts what went in");
            helper.assertValueEqual(big.amount + total(into, key), large, "a large move into the block keeps totals");
            if (moved == 0) {
                break;
            }
        }
        helper.assertTrue(total(into, key) > 0 && big.amount > 0, "the block took nothing or everything");
        for (int i = 0; i < 64 && total(into, key) > 0; i++) {
            long before = total(into, key);
            long moved = move(from, big, key, large);
            helper.assertValueEqual(before - total(into, key), moved, "a large move out counts what came out");
        }
        helper.assertValueEqual(big.amount, large, "emptied in large moves");

        // 7. The block gone and back.
        helper.getLevel().removeBlock(at, false);
        helper.assertTrue(invalidations[0] > 0, "removing the block did not invalidate the cache");
        helper.assertTrue(cache.find() == null, "a handler on a removed block");
        place.run();
        ResourceStorage<K> again = cache.find();
        helper.assertTrue(again != null, "no handler on the block placed again");
        helper.assertValueEqual(total(Objects.requireNonNull(again), key), 0L, "the new block is empty");
    }

    /** Moves in a root transaction that commits when anything moved, as a port does. */
    private static <K> long move(ResourceStorage<K> source, ResourceStorage<K> target, K key, long amount) {
        try (Transaction root = Transaction.openRoot()) {
            long moved = ResourceMoves.move(source, target, key, amount, root);
            if (moved > 0) {
                root.commit();
            }
            return moved;
        }
    }

    private static <K> void drain(GameTestHelper helper, ResourceStorage<K> foreign, Pool<K> own, K key, long amount) {
        for (int i = 0; i < 64 && total(foreign, key) > 0; i++) {
            move(foreign, own, key, amount);
        }
        helper.assertValueEqual(own.amount, amount, "all back on Lib's side");
    }

    private static <K> void assertKept(GameTestHelper helper, Pool<K> own, ResourceStorage<K> foreign, K key,
            long amount, String step) {
        long held = total(foreign, key);
        helper.assertTrue(own.amount + held == amount,
                step + ": lost or made (Lib's side " + own.amount + ", block " + held + ", of " + amount + ")");
    }

    /** What {@code storage} holds of {@code key} over all indices. */
    static <K> long total(ResourceStorage<K> storage, K key) {
        long total = 0;
        for (int index = 0; index < storage.size(); index++) {
            if (key.equals(storage.resourceAt(index))) {
                total += storage.amountAt(index);
            }
        }
        return total;
    }

    /**
     * A handler that simulates like {@code real} but executes only half (rounded up) of what it is asked; with
     * {@code refuseInserts} it takes nothing at all while still promising to.
     */
    private record Halving<K>(ResourceStorage<K> real, boolean refuseInserts) implements ResourceStorage<K> {
        @Override
        public int size() {
            return real.size();
        }

        @Override
        public @Nullable K resourceAt(int index) {
            return real.resourceAt(index);
        }

        @Override
        public long amountAt(int index) {
            return real.amountAt(index);
        }

        @Override
        public long insert(K key, long amount, TransactionContext transaction) {
            return refuseInserts ? 0 : real.insert(key, (amount + 1) / 2, transaction);
        }

        @Override
        public long extract(K key, long amount, TransactionContext transaction) {
            return real.extract(key, (amount + 1) / 2, transaction);
        }

        @Override
        public boolean transactional() {
            return real.transactional();
        }

        @Override
        public long simulateInsert(K key, long amount, TransactionContext transaction) {
            return real.simulateInsert(key, amount, transaction);
        }

        @Override
        public long simulateExtract(K key, long amount, TransactionContext transaction) {
            return real.simulateExtract(key, amount, transaction);
        }
    }

    /** Lib's side: one key, transactional, room for exactly {@code capacity}, starting full. */
    private static final class Pool<K> extends SnapshotJournal<Long> implements ResourceStorage<K> {
        private final K key;
        private final long capacity;
        long amount;

        Pool(K key, long capacity) {
            this.key = key;
            this.capacity = capacity;
            this.amount = capacity;
        }

        @Override
        public int size() {
            return 1;
        }

        @Override
        public @Nullable K resourceAt(int index) {
            return amount > 0 ? key : null;
        }

        @Override
        public long amountAt(int index) {
            return amount;
        }

        @Override
        public long insert(K resource, long wanted, TransactionContext transaction) {
            long moved = resource.equals(key) ? Math.max(0, Math.min(wanted, capacity - amount)) : 0;
            if (moved > 0) {
                updateSnapshots(transaction);
                amount += moved;
            }
            return moved;
        }

        @Override
        public long extract(K resource, long wanted, TransactionContext transaction) {
            long moved = resource.equals(key) ? Math.max(0, Math.min(wanted, amount)) : 0;
            if (moved > 0) {
                updateSnapshots(transaction);
                amount -= moved;
            }
            return moved;
        }

        @Override
        public boolean transactional() {
            return true;
        }

        @Override
        public long simulateInsert(K resource, long wanted, TransactionContext transaction) {
            try (Transaction nested = Transaction.open(transaction)) {
                return insert(resource, wanted, nested);
            }
        }

        @Override
        public long simulateExtract(K resource, long wanted, TransactionContext transaction) {
            try (Transaction nested = Transaction.open(transaction)) {
                return extract(resource, wanted, nested);
            }
        }

        @Override
        protected Long createSnapshot() {
            return amount;
        }

        @Override
        protected void revertToSnapshot(Long snapshot) {
            amount = snapshot;
        }
    }
}
