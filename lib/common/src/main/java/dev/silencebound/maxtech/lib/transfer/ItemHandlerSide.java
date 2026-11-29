package dev.silencebound.maxtech.lib.transfer;

import dev.silencebound.maxtech.lib.platform.KindStorage;
// PLATFORM-LEAK: port moves are NeoForge transfer transactions against the real handlers (ADR-0002, ADR-0018).
import net.neoforged.neoforge.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import net.neoforged.neoforge.transfer.item.ItemResource;
// PLATFORM-LEAK: see above.
import net.neoforged.neoforge.transfer.transaction.Transaction;
// PLATFORM-LEAK: see above.
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * The item handler beside a port as a {@link KindStorage} for {@link KindMoves}: inserts stack like
 * {@link ItemChannel#insertStacking}, extracts take from the index set with {@link #over}. Every NeoForge 26.1 item
 * handler takes part in transactions, so {@link #transactional()} is always true and {@link ItemChannel} moves on the
 * handler itself. This class is where a handler without transactions (the 1.21.1 backport's) answers false and changes
 * at once; {@link ItemChannel} then moves through {@link KindMoves} foreign side last. One per channel, reused for each
 * move, so a move allocates nothing. Server thread only.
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

    @Override
    public long insert(ItemResource resource, long amount, TransactionContext transaction) {
        ResourceHandler<ItemResource> current = handler;
        return current == null
                ? 0
                : ItemChannel.insertStacking(current, resource, (int) Math.min(Integer.MAX_VALUE, amount), transaction);
    }

    @Override
    public long extract(ItemResource resource, long amount, TransactionContext transaction) {
        ResourceHandler<ItemResource> current = handler;
        return current == null
                ? 0
                : current.extract(index, resource, (int) Math.min(Integer.MAX_VALUE, amount), transaction);
    }

    @Override
    public boolean transactional() {
        return true;
    }

    @Override
    public long simulateInsert(ItemResource resource, long amount, TransactionContext transaction) {
        try (Transaction nested = Transaction.open(transaction)) {
            return insert(resource, amount, nested);
        }
    }

    @Override
    public long simulateExtract(ItemResource resource, long amount, TransactionContext transaction) {
        try (Transaction nested = Transaction.open(transaction)) {
            return extract(resource, amount, nested);
        }
    }
}
