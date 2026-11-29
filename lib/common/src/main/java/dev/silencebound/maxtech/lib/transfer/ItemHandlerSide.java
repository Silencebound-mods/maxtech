// port-override: base=a8361a001b260010
package dev.silencebound.maxtech.lib.transfer;

import dev.silencebound.maxtech.lib.platform.KindStorage;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyDirect;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * The item handler beside a port as a {@link KindStorage} for {@link KindMoves}: inserts stack like
 * {@link ItemChannel#insertStacking}, extracts take from the index set with {@link #over}. One per channel, reused for
 * each move, so a move allocates nothing. Server thread only.
 * <p>
 * 1.21.1 port: a 1.21.1 item handler behind a {@link LegacyDirect} wrapper has no transactions, so this side answers
 * {@link #transactional()} false and moves on it at once, past the deferred ledger (as {@code ForeignKinds}); then
 * {@link ItemChannel} moves through {@link KindMoves} foreign side last, which simulates this side, moves Lib's side in
 * a nested transaction, carries this side out last and keeps only what really moved. A direct extract takes the
 * resource from any of the handler's slots, not only {@code index}; the amount is what counts. Every other handler
 * (Lib's own, vendored-api ones) is transactional, as on 26.1.
 */
final class ItemHandlerSide implements KindStorage<ItemResource> {
    private @Nullable ResourceHandler<ItemResource> handler;
    private int index;

    /** Points this side at {@code handler}, extracting from {@code index}; returns this side. */
    ItemHandlerSide over(ResourceHandler<ItemResource> handler, int index) {
        this.handler = handler;
        this.index = index;
        return this;
    }

    /** Lets go of the handler, so a reused side keeps no block's handler alive. */
    void clear() {
        handler = null;
    }

    @Override
    public int size() {
        ResourceHandler<ItemResource> current = handler;
        return current == null ? 0 : current.size();
    }

    @Override
    public @Nullable ItemResource resourceAt(int slot) {
        ResourceHandler<ItemResource> current = handler;
        if (current == null) {
            return null;
        }
        ItemResource resource = current.getResource(slot);
        return resource.isEmpty() ? null : resource;
    }

    @Override
    public long amountAt(int slot) {
        ResourceHandler<ItemResource> current = handler;
        return current == null ? 0 : current.getAmountAsLong(slot);
    }

    /** {@code handler} as direct moves when it is a 1.21.1 handler without transactions, else null. */
    private @Nullable LegacyDirect<ItemResource> direct() {
        return LegacyDirect.of(handler);
    }

    private static int clamp(long amount) {
        return (int) Math.min(Integer.MAX_VALUE, amount);
    }

    @Override
    public long insert(ItemResource resource, long amount, TransactionContext transaction) {
        LegacyDirect<ItemResource> direct = direct();
        if (direct != null) {
            return amount <= 0 ? 0 : direct.insertNow(resource, clamp(amount));
        }
        ResourceHandler<ItemResource> current = handler;
        return current == null ? 0 : ItemChannel.insertStacking(current, resource, clamp(amount), transaction);
    }

    @Override
    public long extract(ItemResource resource, long amount, TransactionContext transaction) {
        LegacyDirect<ItemResource> direct = direct();
        if (direct != null) {
            return amount <= 0 ? 0 : direct.extractNow(resource, clamp(amount));
        }
        ResourceHandler<ItemResource> current = handler;
        return current == null ? 0 : current.extract(index, resource, clamp(amount), transaction);
    }

    @Override
    public boolean transactional() {
        return direct() == null;
    }

    @Override
    public long simulateInsert(ItemResource resource, long amount, TransactionContext transaction) {
        LegacyDirect<ItemResource> direct = direct();
        if (direct != null) {
            return amount <= 0 ? 0 : direct.simulateInsertNow(resource, clamp(amount));
        }
        try (Transaction nested = Transaction.open(transaction)) {
            return insert(resource, amount, nested);
        }
    }

    @Override
    public long simulateExtract(ItemResource resource, long amount, TransactionContext transaction) {
        LegacyDirect<ItemResource> direct = direct();
        if (direct != null) {
            return amount <= 0 ? 0 : direct.simulateExtractNow(resource, clamp(amount));
        }
        try (Transaction nested = Transaction.open(transaction)) {
            return extract(resource, amount, nested);
        }
    }
}
