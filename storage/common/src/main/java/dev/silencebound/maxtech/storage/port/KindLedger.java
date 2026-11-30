package dev.silencebound.maxtech.storage.port;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.platform.KindStorage;
// PLATFORM-LEAK: the storage bus moves inside its network's NeoForge transfer transactions (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.SnapshotJournal;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.slf4j.Logger;

/**
 * The storage bus's moves on a {@link KindStorage} without transactions that simulates (Mekanism's chemicals): the bus
 * moves inside its network's transaction, so it can neither put the handler last nor undo a move the handler made
 * (Mekanism's faces are one-way by default: a tank's front only gives, its other faces only take, so moving a take back
 * in would fail). So a move is simulated and counted, and carried out when the root transaction commits; a rollback
 * just forgets it, and the handler never changes for a transaction that does not commit.
 *
 * <p>
 * Every bus shares the one ledger, so moves of one transaction on the same block (two buses, two faces) count against
 * each other: a take is simulated together with the takes of the same key still pending, a store with the stores of the
 * same key, and a store of a second key waits while a store of another one is pending on the block (a tank holds one
 * chemical). The commit carries out each move through the face that counted it, in order. A handler whose execute then
 * moves less than its simulation promised (it changed in between, or its simulation does not match) leaves the
 * difference made (a take) or lost (a store); that is logged, and the bus's next look corrects the index. Allocates
 * only to grow its log. Server thread only.
 */
final class KindLedger extends SnapshotJournal<Integer> {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The one ledger of every storage bus; transactions are per thread and buses run on the server thread. */
    static final KindLedger LEDGER = new KindLedger();

    /** Each pending move: the handler (its face), the block, the kind, the key and the signed amount. */
    private final ObjectArrayList<KindStorage<?>> handlers = new ObjectArrayList<>();
    private final ObjectArrayList<Object> levels = new ObjectArrayList<>();
    private final LongArrayList positions = new LongArrayList();
    private final ObjectArrayList<ResourceKind<?>> kinds = new ObjectArrayList<>();
    private final ObjectArrayList<Object> keys = new ObjectArrayList<>();
    private final LongArrayList amounts = new LongArrayList();
    private int mismatches;

    private KindLedger() {
    }

    /**
     * Counts a store of up to {@code amount} of {@code key} into {@code handler} (the block {@code pos} in
     * {@code level}), carried out when the root commits; returns what it counted.
     */
    <K> long insert(KindStorage<K> handler, Object level, long pos, ResourceKind<K> kind, K key, long amount,
            TransactionContext transaction) {
        long pending = 0;
        for (int i = 0; i < handlers.size(); i++) {
            long signed = amounts.getLong(i);
            if (signed > 0 && same(i, level, pos, kind)) {
                if (!key.equals(keys.get(i))) {
                    // One key at a time per block until the commit.
                    return 0;
                }
                pending += signed;
            }
        }
        long room = Math.clamp(handler.simulateInsert(key, pending + amount, transaction) - pending, 0, amount);
        if (room > 0) {
            record(handler, level, pos, kind, key, room, transaction);
        }
        return room;
    }

    /** Counts a take of up to {@code amount}; like {@link #insert}. */
    <K> long extract(KindStorage<K> handler, Object level, long pos, ResourceKind<K> kind, K key, long amount,
            TransactionContext transaction) {
        long pending = 0;
        for (int i = 0; i < handlers.size(); i++) {
            long signed = amounts.getLong(i);
            if (signed < 0 && same(i, level, pos, kind) && key.equals(keys.get(i))) {
                pending -= signed;
            }
        }
        long given = Math.clamp(handler.simulateExtract(key, pending + amount, transaction) - pending, 0, amount);
        if (given > 0) {
            record(handler, level, pos, kind, key, -given, transaction);
        }
        return given;
    }

    // Levels and kinds are compared by identity: one level object per dimension, one kind object per id.
    @SuppressWarnings("ReferenceEquality")
    private boolean same(int i, Object level, long pos, ResourceKind<?> kind) {
        return positions.getLong(i) == pos && levels.get(i) == level && kinds.get(i) == kind;
    }

    private void record(KindStorage<?> handler, Object level, long pos, ResourceKind<?> kind, Object key, long signed,
            TransactionContext transaction) {
        updateSnapshots(transaction);
        handlers.add(handler);
        levels.add(level);
        positions.add(pos);
        kinds.add(kind);
        keys.add(key);
        amounts.add(signed);
    }

    /** How many pending moves there are; tests read it. */
    int pending() {
        return handlers.size();
    }

    /** How many commits moved a different amount than counted (each logged); tests read it. */
    int mismatches() {
        return mismatches;
    }

    @Override
    protected Integer createSnapshot() {
        return handlers.size();
    }

    @Override
    protected void revertToSnapshot(Integer mark) {
        truncate(mark);
    }

    private void truncate(int size) {
        handlers.size(size);
        levels.size(size);
        positions.size(size);
        kinds.size(size);
        keys.size(size);
        amounts.size(size);
    }

    /**
     * Carries out the committed moves in order; a root opened by another journal's commit is done on its own commit.
     */
    @Override
    protected void onRootCommit(Integer originalState) {
        if (isInTransaction()) {
            return;
        }
        int size = handlers.size();
        try {
            for (int i = 0; i < size; i++) {
                apply(handlers.get(i), keys.get(i), amounts.getLong(i));
            }
        } finally {
            truncate(0);
        }
    }

    @SuppressWarnings("unchecked") // each entry's key is of its handler's kind
    private <K> void apply(KindStorage<K> handler, Object key, long signed) {
        K what = (K) key;
        // A handler without transactions changes at once and ignores the transaction; the commit runs outside one.
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = signed > 0
                    ? handler.insert(what, signed, transaction)
                    : handler.extract(what, -signed, transaction);
            long counted = Math.abs(signed);
            if (moved != counted) {
                mismatches++;
                LOGGER.error("Storage bus: {} counted {} x {} {} but it moved {}; {} {}", handler, counted, what,
                        signed > 0 ? "in" : "out", moved, Math.abs(counted - moved),
                        (signed > 0) == (moved < counted) ? "lost" : "made");
            }
            transaction.commit();
        }
    }
}
