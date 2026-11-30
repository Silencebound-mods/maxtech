package dev.silencebound.maxtech.storage.port;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.platform.KindStorage;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
// PLATFORM-LEAK: every port move is a NeoForge transfer transaction against the real handlers (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import org.slf4j.Logger;

/**
 * {@link PortTransfers}' single-key moves for a kind other than items and fluids, between the faced block's
 * {@link KindStorage} (from the kind's bridge, {@link PortKinds}) and the network, each one operation in its own root
 * transaction (ADR-0017, ADR-0018):
 * <ul>
 * <li>A transactional handler moves as items do: simulated, the network moves, then the handler moves exactly that, and
 * a broken promise rolls everything back.</li>
 * <li>A handler without transactions (Mekanism's, which simulate, or one that only executes) goes last: its simulation
 * or upper bound says how much to offer, the network moves that in a nested transaction, the handler executes, and the
 * network keeps exactly what the handler really moved; the root then commits with nothing in between. The network is
 * the side that rolls back, so a handler that only executes is fine here.</li>
 * </ul>
 * Never more than {@code amount}; the network caps it at one batch. Server thread, outside any transaction.
 */
final class PortKindMoves {
    private static final Logger LOGGER = LogUtils.getLogger();

    private PortKindMoves() {
    }

    /**
     * One import operation: up to {@code amount} of {@code resource} from {@code source} into the network as
     * {@code key}; returns what moved, 0 when nothing could or the network refused.
     */
    static <K> long pull(KindStorage<K> source, KindKey<?> key, K resource, long amount, StorageTransfer transfer) {
        if (amount <= 0) {
            return 0;
        }
        long moved;
        try (Transaction root = Transaction.openRoot()) {
            moved = source.transactional()
                    ? pullTransactional(source, key, resource, amount, transfer, root)
                    : pullForeign(source, key, resource, amount, transfer, root);
            if (moved <= 0) {
                return 0;
            }
            root.commit();
        }
        transfer.network().transferred(key, moved);
        return moved;
    }

    /**
     * One export operation: up to {@code amount} of {@code key} out of the network into {@code target} as
     * {@code resource}; returns what moved, 0 when the target has no room, the network holds none or refused.
     */
    static <K> long push(KindStorage<K> target, KindKey<?> key, K resource, long amount, StorageTransfer transfer) {
        if (amount <= 0) {
            return 0;
        }
        long moved;
        try (Transaction root = Transaction.openRoot()) {
            moved = target.transactional()
                    ? pushTransactional(target, key, resource, amount, transfer, root)
                    : pushForeign(target, key, resource, amount, transfer, root);
            if (moved <= 0) {
                return 0;
            }
            root.commit();
        }
        transfer.network().transferred(key, moved);
        return moved;
    }

    private static <K> long pullTransactional(KindStorage<K> source, KindKey<?> key, K resource, long amount,
            StorageTransfer transfer, Transaction root) {
        long available = source.simulateExtract(resource, amount, root);
        if (available <= 0) {
            return 0;
        }
        long stored = transfer.insert(key, Math.min(available, amount), root);
        if (stored <= 0) {
            return 0;
        }
        return source.extract(resource, stored, root) == stored ? stored : 0;
    }

    private static <K> long pushTransactional(KindStorage<K> target, KindKey<?> key, K resource, long amount,
            StorageTransfer transfer, Transaction root) {
        long room = target.simulateInsert(resource, amount, root);
        if (room <= 0) {
            return 0;
        }
        long taken = transfer.extract(key, Math.min(room, amount), root);
        if (taken <= 0) {
            return 0;
        }
        return target.insert(resource, taken, root) == taken ? taken : 0;
    }

    /** The source cannot roll back: it executes last, after the network took what it will give. */
    private static <K> long pullForeign(KindStorage<K> source, KindKey<?> key, K resource, long amount,
            StorageTransfer transfer, Transaction root) {
        long offer = Math.min(amount, source.simulateExtract(resource, amount, root));
        if (offer <= 0) {
            return 0;
        }
        long done;
        try (Transaction part = Transaction.open(root)) {
            long put = transfer.insert(key, offer, part);
            if (put <= 0) {
                return 0;
            }
            done = Math.clamp(source.extract(resource, put, part), 0, put);
            if (done == put) {
                part.commit();
                return done;
            }
        }
        // The handler gave less than the network took (a simulation that promised too much, or an upper bound): the
        // nested part rolled back, so the network takes exactly what the handler gave.
        return done > 0 ? keepGiven(source, key, resource, done, transfer, root) : 0;
    }

    /** The target cannot roll back: it executes last, after the network gave what it will take. */
    private static <K> long pushForeign(KindStorage<K> target, KindKey<?> key, K resource, long amount,
            StorageTransfer transfer, Transaction root) {
        long offer = Math.min(amount, target.simulateInsert(resource, amount, root));
        if (offer <= 0) {
            return 0;
        }
        long done;
        try (Transaction part = Transaction.open(root)) {
            long taken = transfer.extract(key, offer, part);
            if (taken <= 0) {
                return 0;
            }
            done = Math.clamp(target.insert(resource, taken, part), 0, taken);
            if (done == taken) {
                part.commit();
                return done;
            }
        }
        return done > 0 ? payTaken(target, key, resource, done, transfer, root) : 0;
    }

    /**
     * After the handler gave {@code done}: the network stores it again. It took more a moment ago, so it normally does;
     * what it no longer takes goes back to the handler, and only what neither takes is logged as lost.
     */
    private static <K> long keepGiven(KindStorage<K> source, KindKey<?> key, K resource, long done,
            StorageTransfer transfer, TransactionContext root) {
        long again = Math.clamp(transfer.insert(key, done, root), 0, done);
        if (again < done) {
            long back = Math.clamp(source.insert(resource, done - again, root), 0, done - again);
            if (back < done - again) {
                LOGGER.error("Port: a handler without transactions gave {} of {}, the network took {} and the handler"
                        + " took back {}; {} lost", done, key, again, back, done - again - back);
            }
        }
        return again;
    }

    /**
     * After the handler took {@code done}: the network gives it again. It gave more a moment ago, so it normally does;
     * what it no longer gives is taken back out of the handler, and only what neither gives is logged as made.
     */
    private static <K> long payTaken(KindStorage<K> target, KindKey<?> key, K resource, long done,
            StorageTransfer transfer, TransactionContext root) {
        long again = Math.clamp(transfer.extract(key, done, root), 0, done);
        if (again < done) {
            long back = Math.clamp(target.extract(resource, done - again, root), 0, done - again);
            if (back < done - again) {
                LOGGER.error("Port: a handler without transactions took {} of {}, the network gave {} and the handler"
                        + " gave back {}; {} made", done, key, again, back, done - again - back);
            }
        }
        return again;
    }
}
