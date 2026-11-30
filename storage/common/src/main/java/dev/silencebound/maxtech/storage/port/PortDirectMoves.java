package dev.silencebound.maxtech.storage.port;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyDirect;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyDirectJournal;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyForeignLast;
import dev.silencebound.maxtech.lib.shim.transfer.resource.Resource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import dev.silencebound.maxtech.storage.network.OperationMoves;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Port only (1.21.1): {@link PortTransfers}' moves when the inventory is a 1.21.1 handler without transactions that
 * wants direct moves ({@link LegacyDirect}: fluid tanks and item handlers without {@code setStackInSlot}). 26.1's order
 * (simulate the inventory, move the network, then the inventory for exactly that, roll back on a broken promise) would
 * go through Lib's ledger there, whose deferred moves can duplicate or lose what a handler fails to do on commit. Here
 * each move runs foreign side last, as Lib's own ports do ({@link LegacyForeignLast}): the network moves in a nested
 * transaction, the handler at once, and the network keeps exactly what the handler really moved; then the root commits
 * with nothing in between.
 *
 * <p>
 * {@link #pull} and {@link #push} are one network operation each ({@link StorageTransfer#insert}/
 * {@link StorageTransfer#extract} pay for themselves). The multi-slot moves are one operation over several resources,
 * paid once at the end, as on 26.1 (M7E decision 4); since the handler cannot roll back, a payment that fails after the
 * moves keeps them unpaid instead of rolling them back. A move takes the resource from or puts it into any of the
 * handler's slots, not one index. Server thread, outside any transaction, like {@link PortTransfers}.
 *
 * <p>
 * The storage bus ({@link PortStorage}) moves inside its network's transactions, so its 1.21.1 side cannot go last:
 * {@link #busInsert} and {@link #busExtract} move a direct handler at once through a {@link LegacyDirectJournal}, which
 * undoes exactly what moved if the transaction rolls back.
 */
final class PortDirectMoves {
    private static final Logger LOGGER = LogUtils.getLogger();

    private PortDirectMoves() {
    }

    /** The network as the transactional side of one move; each call is one operation, kept only when it moved. */
    private record Network<T>(KindKey<?> key, StorageTransfer transfer) implements LegacyForeignLast.LibSide<T> {
        @Override
        public int insert(T resource, int amount, TransactionContext transaction) {
            try (Transaction move = Transaction.open(transaction)) {
                long stored = transfer.insert(key, amount, move);
                if (stored <= 0) {
                    return 0;
                }
                move.commit();
                return (int) stored;
            }
        }

        @Override
        public int extract(T resource, int amount, TransactionContext transaction) {
            try (Transaction move = Transaction.open(transaction)) {
                long taken = transfer.extract(key, amount, move);
                if (taken <= 0) {
                    return 0;
                }
                move.commit();
                return (int) taken;
            }
        }
    }

    private static <T extends Resource> int from(LegacyDirect<T> source, T resource, KindKey<?> key, int amount,
            StorageTransfer transfer) {
        try (Transaction root = Transaction.openRoot()) {
            int moved = LegacyForeignLast.from(source, new Network<>(key, transfer), resource, amount, root);
            root.commit();
            return moved;
        }
    }

    private static <T extends Resource> int into(LegacyDirect<T> target, T resource, KindKey<?> key, int amount,
            StorageTransfer transfer) {
        try (Transaction root = Transaction.openRoot()) {
            int moved = LegacyForeignLast.into(new Network<>(key, transfer), target, resource, amount, root);
            root.commit();
            return moved;
        }
    }

    /**
     * The storage bus's store: into a direct handler at once through {@code journal}, else as on 26.1
     * ({@link PortTransfers#insertStacking}).
     */
    static <T extends Resource> long busInsert(LegacyDirectJournal journal, ResourceHandler<T> handler, T resource,
            int amount, TransactionContext transaction) {
        LegacyDirect<T> direct = LegacyDirect.of(handler);
        return direct != null
                ? journal.insert(direct, resource, amount, transaction)
                : PortTransfers.insertStacking(handler, resource, amount, transaction);
    }

    /** The storage bus's take: from a direct handler at once through {@code journal}, else as on 26.1. */
    static <T extends Resource> long busExtract(LegacyDirectJournal journal, ResourceHandler<T> handler, T resource,
            int amount, TransactionContext transaction) {
        LegacyDirect<T> direct = LegacyDirect.of(handler);
        return direct != null
                ? journal.extract(direct, resource, amount, transaction)
                : handler.extract(resource, amount, transaction);
    }

    /** {@link PortTransfers#pull} on a direct handler. */
    static <T extends Resource> long pull(LegacyDirect<T> source, T resource, int amount, StorageTransfer transfer) {
        KindKey<?> key = transfer.kindKey(StackKeys.of(resource));
        int moved = amount <= 0 ? 0 : from(source, resource, key, amount, transfer);
        if (moved > 0) {
            transfer.network().transferred(key, moved);
        }
        return moved;
    }

    /** {@link PortTransfers#push} on a direct handler. */
    static <T extends Resource> long push(LegacyDirect<T> target, KindKey<?> key, T resource, int amount,
            StorageTransfer transfer) {
        int moved = amount <= 0 ? 0 : into(target, resource, key, amount, transfer);
        if (moved > 0) {
            transfer.network().transferred(key, moved);
        }
        return moved;
    }

    /**
     * {@link PortTransfers#pullMany} on a direct handler: one paid operation over the indices, from {@code start} on,
     * that the filter accepts, up to the operation's budget, as on 26.1. Each index moves foreign side last inside the
     * operation (no cost of its own), so the handler has really given what the network kept; the operation is paid at
     * the end. The handler cannot roll back, so if that payment fails after something moved (the energy dropped during
     * the moves; {@link StorageTransfer#beginOperation} capped the budget at what it paid for), the moves stand unpaid
     * rather than lose or duplicate the items.
     */
    static <T extends Resource> long pullMany(LegacyDirect<T> direct, ResourceHandler<T> source, int start,
            PortFilter filter, int amount, ResourceKind<?> kind, StorageTransfer transfer,
            OperationMoves<KindKey<?>> moves) {
        long moved = pullSlots(direct, source, start, filter, amount, kind, transfer, moves);
        if (moved > 0) {
            moves.reportTo(transfer.network());
        }
        return moved;
    }

    /** {@link #pullMany} without the report to the network's observer (the part a unit test can reach). */
    // The refused resource is skipped by identity, as in PortTransfers.pullMany.
    @SuppressWarnings("ReferenceEquality")
    static <T extends Resource> long pullSlots(LegacyDirect<T> direct, ResourceHandler<T> source, int start,
            PortFilter filter, int amount, ResourceKind<?> kind, StorageTransfer transfer,
            OperationMoves<KindKey<?>> moves) {
        moves.clear();
        int size = source.size();
        if (amount <= 0 || size == 0) {
            return 0;
        }
        int first = start < size ? start : 0;
        // As PortTransfers.pullMany: a slot full of what the filter refused is checked once, by identity.
        @Nullable
        T refused = null;
        int from = 0;
        for (; from < size; from++) {
            int index = first + from < size ? first + from : first + from - size;
            T resource = source.getResource(index);
            if (resource.isEmpty() || resource == refused || source.getAmountAsLong(index) <= 0) {
                continue;
            }
            if (filter.accepts(resource)) {
                break;
            }
            refused = resource;
        }
        if (from == size) {
            return 0;
        }
        long budget = Math.min(amount, transfer.beginOperation(kind));
        if (budget <= 0) {
            return 0;
        }
        long moved = 0;
        try (Transaction root = Transaction.openRoot()) {
            try {
                for (int n = from; n < size && moved < budget; n++) {
                    int index = first + n < size ? first + n : first + n - size;
                    T resource = source.getResource(index);
                    if (resource.isEmpty() || resource == refused || source.getAmountAsLong(index) <= 0
                            || !filter.accepts(resource)) {
                        continue;
                    }
                    KindKey<?> key = transfer.kindKey(StackKeys.of(resource));
                    int part = LegacyForeignLast.from(direct, new Network<>(key, transfer), resource,
                            (int) Math.min(budget - moved, Integer.MAX_VALUE), root);
                    if (part > 0) {
                        moved += part;
                        moves.add(key, part, index);
                    }
                }
            } finally {
                settle(kind, moved, transfer, root);
            }
        }
        return moved;
    }

    /**
     * {@link PortTransfers#pushMany} on a direct handler: one paid operation over the keys of {@code list}, from
     * {@code start} on, that the network holds and the target may take, up to the operation's budget and each entry's
     * room; at most {@code maxTries} keys that may fit are tried. Each key moves foreign side last inside the
     * operation; payment as {@link #pullMany}.
     */
    @SuppressWarnings("unchecked") // the list of a kind holds resources of the target's kind only
    static <T extends Resource> long pushMany(LegacyDirect<T> direct, ResourceHandler<T> target, PortExports list,
            int start, long[] room, int maxTries, int amount, ResourceKind<?> kind, StorageTransfer transfer,
            OperationMoves<KindKey<?>> moves) {
        moves.clear();
        int size = list.size();
        if (amount <= 0 || size == 0) {
            return 0;
        }
        long budget = Math.min(amount, transfer.beginOperation(kind));
        if (budget <= 0) {
            return 0;
        }
        long moved = 0;
        try (Transaction root = Transaction.openRoot()) {
            try {
                int first = start >= 0 && start < size ? start : 0;
                int tries = 0;
                int looks = 0;
                int maxLooks = PortTransfers.looksFor(maxTries);
                for (int n = 0; n < size && moved < budget && tries < maxTries && looks < maxLooks; n++) {
                    int i = first + n < size ? first + n : first + n - size;
                    int entry = list.entry(i);
                    long allowed = Math.min(budget - moved, room[entry]);
                    if (allowed <= 0) {
                        continue;
                    }
                    KindKey<?> key = list.key(i);
                    if (transfer.network().amount(key) <= 0) {
                        continue;
                    }
                    looks++;
                    T resource = (T) list.resource(i);
                    if (!PortTransfers.mayFit(target, resource)) {
                        continue;
                    }
                    tries++;
                    int part = LegacyForeignLast.into(new Network<>(key, transfer), direct, resource,
                            (int) Math.min(allowed, Integer.MAX_VALUE), root);
                    if (part > 0) {
                        moved += part;
                        room[entry] -= part;
                        moves.add(key, part, i);
                    }
                }
            } finally {
                settle(kind, moved, transfer, root);
            }
        }
        if (moved > 0) {
            moves.reportTo(transfer.network());
        }
        return moved;
    }

    /**
     * Ends the operation {@link #pullMany} or {@link #pushMany} opened: pays for {@code moved}, then commits
     * {@code root}, whatever happened before (it runs in a {@code finally}). Every slot that moved has already changed
     * the 1.21.1 handler for real and its network side sits in {@code root}, so the root must commit even when a later
     * slot threw; aborting it would lose (pulled) or duplicate (pushed) what the earlier slots moved. One root for the
     * whole operation (not one per slot) keeps it one paid operation. A failed payment after real moves is logged and
     * the moves stay unpaid; that is practically unreachable (the budget is capped by the energy
     * {@link StorageTransfer#beginOperation} found affordable), and then the transfer is free, never a loss or a dupe.
     */
    static void settle(ResourceKind<?> kind, long moved, StorageTransfer transfer, Transaction root) {
        try {
            if (!transfer.finishOperation(kind, moved, root) && moved > 0) {
                LOGGER.warn("Port operation of {} x {} moved without a transaction but could not be paid; kept unpaid",
                        moved, kind);
            }
        } finally {
            root.commit();
        }
    }
}
