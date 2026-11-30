package dev.silencebound.maxtech.storage.crafting.provider;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.platform.CachedBlockLookup;
import dev.silencebound.maxtech.lib.platform.KindLookup;
import dev.silencebound.maxtech.lib.platform.KindStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
// PLATFORM-LEAK: the provider's moves are NeoForge transfer transactions against the real handlers (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * A provider's view of its machine for every stored kind other than items and fluids (Mekanism's chemicals, say),
 * through each kind's transfer bridge: one cached handler lookup per face and kind, made on first use. Pushes and pulls
 * follow the ports' rules (ADR-0017, ADR-0018): a handler with transactions moves inside the provider's transaction; a
 * handler without goes last, and only if it simulates.
 *
 * <ul>
 * <li>Push: a batch's foreign inputs must all simulate in full before any is carried out. If a carried-out insert still
 * comes in short, the provider takes back what went in where the handler allows and refuses the batch. What it cannot
 * take back has really moved: the batch then counts as pushed, and the rest of its foreign inputs go into the network
 * instead, so nothing is lost and nothing made.</li>
 * <li>Pull: up to the amount expected, into the network first (in a nested transaction), then exactly what the network
 * took out of the handler; a handler that gave less keeps the network at what it really gave.</li>
 * </ul>
 * Server thread only.
 */
final class ProviderKinds {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** A face and kind looked up once that has no bridge. */
    private static final Object NO_BRIDGE = new Object();

    /** Per face and kind index: the kind's cached lookup, {@link #NO_BRIDGE}, or null before the first look. */
    private @Nullable Object[] caches = new Object[0];
    /** Whether the lookups are still wanted (the provider is there), and what to tell when a handler changes. */
    private final BooleanSupplier valid;
    private final Runnable changed;

    ProviderKinds(BooleanSupplier valid, Runnable changed) {
        this.valid = valid;
        this.changed = changed;
    }

    /** Forgets every lookup (the provider moved or started again). */
    void forget() {
        caches = new Object[0];
    }

    /**
     * The handler of {@code kind} on {@code face} of the block at {@code target}, or null when there is none; items,
     * fluids and energy have none here.
     */
    @SuppressWarnings("unchecked") // each slot holds the lookup made for its own kind
    <K> @Nullable KindStorage<K> storage(ServerLevel level, BlockPos target, Direction face, ResourceKind<K> kind) {
        if (kind == ResourceKinds.ITEM || kind == ResourceKinds.FLUID || kind == ResourceKinds.ENERGY) {
            return null;
        }
        int count = ResourceKinds.count();
        if (caches.length != 6 * count) {
            caches = new Object[6 * count];
        }
        int slot = face.get3DDataValue() * count + kind.index();
        Object cached = caches[slot];
        if (cached == null) {
            Optional<KindLookup<K>> lookup = Platform.get().transfer().kind(kind);
            cached = lookup.isEmpty() ? NO_BRIDGE : lookup.get().cache(level, target, face, valid, changed);
            caches[slot] = cached;
        }
        return cached instanceof CachedBlockLookup<?> found ? ((CachedBlockLookup<KindStorage<K>>) found).find() : null;
    }

    /** Whether {@code storage} holds any of {@code key}. */
    static boolean holds(KindStorage<?> storage, KindKey<?> key) {
        for (int i = 0; i < storage.size(); i++) {
            if (key.key().equals(storage.resourceAt(i)) && storage.amountAt(i) > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Inserts all {@code need} of {@code key} into a handler with transactions as part of {@code root}; false when it
     * takes less (the caller then refuses the batch and the root rolls it back).
     */
    @SuppressWarnings("unchecked") // the handler was looked up for the key's kind
    static boolean insertTransactional(KindStorage<?> storage, KindKey<?> key, long need, TransactionContext root) {
        return ((KindStorage<Object>) storage).insert(key.key(), need, root) == need;
    }

    /** Whether a handler without transactions promises to take all {@code need} of {@code key}. */
    @SuppressWarnings("unchecked") // see above
    static boolean promises(KindStorage<?> storage, KindKey<?> key, long need, TransactionContext root) {
        return storage.simulates() && ((KindStorage<Object>) storage).simulateInsert(key.key(), need, root) >= need;
    }

    /**
     * Carries out the inserts into handlers without transactions, last, after every other input went in as part of
     * {@code root}: {@code storages[i]} is null for every input that is not one of them. Returns true when the batch
     * stays pushed (the caller commits {@code root}), false when it is refused (the caller rolls {@code root} back, and
     * nothing foreign remains in the machine).
     */
    @SuppressWarnings("unchecked") // see above
    static boolean insertForeign(@Nullable KindStorage<?>[] storages, KindKey<?>[] keys, long[] needs,
            @Nullable NetworkState network, TransactionContext root) {
        long[] done = new long[keys.length];
        int shortAt = -1;
        for (int i = 0; i < keys.length; i++) {
            KindStorage<Object> storage = (KindStorage<Object>) storages[i];
            if (storage == null) {
                continue;
            }
            done[i] = Math.clamp(storage.insert(keys[i].key(), needs[i], root), 0, needs[i]);
            if (done[i] < needs[i]) {
                shortAt = i;
                break;
            }
        }
        if (shortAt < 0) {
            return true;
        }
        // A simulation promised more than the insert took: take back what went in, newest first.
        long stranded = 0;
        for (int i = shortAt; i >= 0; i--) {
            KindStorage<Object> storage = (KindStorage<Object>) storages[i];
            if (storage != null && done[i] > 0) {
                done[i] -= Math.clamp(storage.extract(keys[i].key(), done[i], root), 0, done[i]);
                stranded += done[i];
            }
        }
        if (stranded == 0) {
            return false;
        }
        // Some of it stays in the machine whatever happens: the batch goes as it is, and what of its foreign inputs
        // did not go in is stored in the network, so the job's buffer, which lets go of the whole batch, loses none.
        for (int i = 0; i < keys.length; i++) {
            if (storages[i] == null || done[i] >= needs[i]) {
                continue;
            }
            long rest = needs[i] - done[i];
            long stored = network == null ? 0 : Math.clamp(network.insert(keys[i], rest, root), 0, rest);
            if (stored < rest) {
                LOGGER.error(
                        "Pattern provider: a handler without transactions took {} of {} {} and kept it; the"
                                + " network took {} of the other {}; {} lost",
                        done[i], needs[i], keys[i], stored, rest, rest - stored);
            }
        }
        LOGGER.warn("Pattern provider: a machine took less than it promised and kept it; a batch went in short");
        return true;
    }

    /**
     * One pull operation: up to {@code amount} of {@code key} out of {@code source} into the network; returns what
     * moved, 0 when the source has none, or -1 when it has some and the network took none.
     */
    @SuppressWarnings("unchecked") // see above
    static long pull(KindStorage<?> source, KindKey<?> key, long amount, StorageTransfer transfer) {
        KindStorage<Object> storage = (KindStorage<Object>) source;
        Object resource = key.key();
        try (Transaction root = Transaction.openRoot()) {
            long offer = Math.min(amount, storage.simulateExtract(resource, amount, root));
            if (offer <= 0) {
                return 0;
            }
            long moved;
            if (storage.transactional()) {
                long stored = transfer.insert(key, offer, root);
                moved = stored > 0 && storage.extract(resource, stored, root) == stored ? stored : 0;
            } else {
                moved = pullForeign(storage, key, resource, offer, transfer, root);
            }
            if (moved <= 0) {
                return -1;
            }
            root.commit();
            return moved;
        }
    }

    /** The source cannot roll back: it gives last, after the network took what it will get. */
    private static long pullForeign(KindStorage<Object> source, KindKey<?> key, Object resource, long offer,
            StorageTransfer transfer, Transaction root) {
        long given;
        try (Transaction part = Transaction.open(root)) {
            long put = transfer.insert(key, offer, part);
            if (put <= 0) {
                return 0;
            }
            given = Math.clamp(source.extract(resource, put, part), 0, put);
            if (given == put) {
                part.commit();
                return given;
            }
        }
        if (given <= 0) {
            return 0;
        }
        // The part rolled back: the network stores exactly what the source gave; it took more a moment ago.
        long again = Math.clamp(transfer.insert(key, given, root), 0, given);
        if (again < given) {
            long back = Math.clamp(source.insert(resource, given - again, root), 0, given - again);
            if (back < given - again) {
                LOGGER.error("Pattern provider: a handler without transactions gave {} of {}, the network took {} and"
                        + " the handler took back {}; {} lost", given, key, again, back, given - again - back);
            }
        }
        return again;
    }

    /** Whether {@code key} reaches a machine through this class: a stored kind other than items and fluids. */
    static boolean handles(KindKey<?> key) {
        return !StorageKeys.movable(key) && StorageKeys.storable(key);
    }
}
