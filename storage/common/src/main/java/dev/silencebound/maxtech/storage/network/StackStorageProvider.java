package dev.silencebound.maxtech.storage.network;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
// PLATFORM-LEAK: as in StorageProvider.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;

/**
 * A {@link StorageProvider} still written against {@link StackKey}s: it implements the stack key methods, and the kind
 * key ones hand it the item or fluid inside a key and move nothing of any other kind. An adapter for the providers not
 * moved to kind keys yet (ports, subnets; KindKey part b2), removed in part e. Server thread only.
 */
public interface StackStorageProvider extends StorageProvider {
    @Override
    long insert(StackKey key, long amount, TransactionContext transaction);

    @Override
    long extract(StackKey key, long amount, TransactionContext transaction);

    @Override
    long amount(StackKey key);

    @Override
    default long insert(KindKey<?> key, long amount, TransactionContext transaction) {
        StackKey stack = StorageKeys.stack(key);
        return stack == null ? 0 : insert(stack, amount, transaction);
    }

    @Override
    default long extract(KindKey<?> key, long amount, TransactionContext transaction) {
        StackKey stack = StorageKeys.stack(key);
        return stack == null ? 0 : extract(stack, amount, transaction);
    }

    @Override
    default long amount(KindKey<?> key) {
        StackKey stack = StorageKeys.stack(key);
        return stack == null ? 0 : amount(stack);
    }
}
