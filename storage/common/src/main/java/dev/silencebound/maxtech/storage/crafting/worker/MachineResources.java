package dev.silencebound.maxtech.storage.crafting.worker;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.platform.CachedBlockLookup;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.network.ResourceMoves;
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
 * A worker's (or provider's) view of its machine for every stored type other than items and fluids (Mekanism's
 * chemicals, say), through each type's transfer bridge: one cached handler lookup per face and type, made on first use.
 * Pushes and pulls follow the ports' rules (ADR-0017, ADR-0018): a handler with transactions moves inside the
 * provider's transaction; a handler without goes last, and only if it simulates.
 *
 * <ul>
 * <li>Push: a batch's foreign inputs must all simulate in full before any is carried out. If a carried-out insert still
 * comes in short, the provider takes back what went in where the handler allows and refuses the batch. What it cannot
 * take back has really moved: the batch then counts as pushed, and the rest of its foreign inputs go into the network
 * instead, so nothing is lost and nothing made.</li>
 * <li>Pull: up to the amount expected, as a port pulls ({@link ResourceMoves#pull}).</li>
 * </ul>
 * Server thread only.
 */
final class MachineResources {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** A face and type looked up once that has no bridge. */
    private static final Object NO_BRIDGE = new Object();
    /** {@link #insertForeign}'s answers: the batch is refused, went in whole, or went in short and stays pushed. */
    static final int REFUSED = 0;
    static final int WHOLE = 1;
    static final int SHORT = 2;

    /** Per face and type index: the type's cached lookup, {@link #NO_BRIDGE}, or null before the first look. */
    private @Nullable Object[] caches = new Object[0];
    /** Whether the lookups are still wanted (the provider is there), and what to tell when a handler changes. */
    private final BooleanSupplier valid;
    private final Runnable changed;

    MachineResources(BooleanSupplier valid, Runnable changed) {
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
    @SuppressWarnings("unchecked") // each slot holds the lookup made for its own type
    <K> @Nullable ResourceStorage<K> storage(ServerLevel level, BlockPos target, Direction face, ResourceType<K> kind) {
        if (kind == ResourceTypes.ITEM || kind == ResourceTypes.FLUID || kind == ResourceTypes.ENERGY) {
            return null;
        }
        int count = ResourceTypes.count();
        if (caches.length != 6 * count) {
            caches = new Object[6 * count];
        }
        int slot = face.get3DDataValue() * count + kind.index();
        Object cached = caches[slot];
        if (cached == null) {
            Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind(kind);
            cached = lookup.isEmpty() ? NO_BRIDGE : lookup.get().cache(level, target, face, valid, changed);
            caches[slot] = cached;
        }
        return cached instanceof CachedBlockLookup<?> found
                ? ((CachedBlockLookup<ResourceStorage<K>>) found).find()
                : null;
    }

    /** Whether {@code storage} holds any of {@code key}. */
    static boolean holds(ResourceStorage<?> storage, StoredKey<?> key) {
        for (int i = 0; i < storage.size(); i++) {
            if (key.key().equals(storage.resourceAt(i)) && storage.amountAt(i) > 0) {
                return true;
            }
        }
        return false;
    }

    /** How much of {@code key} {@code storage} holds over all its slots. */
    static long amount(ResourceStorage<?> storage, StoredKey<?> key) {
        long total = 0;
        for (int i = 0; i < storage.size(); i++) {
            if (key.key().equals(storage.resourceAt(i))) {
                total += Math.max(0, storage.amountAt(i));
            }
        }
        return total;
    }

    /**
     * Inserts all {@code need} of {@code key} into a handler with transactions as part of {@code root}; false when it
     * takes less (the caller then refuses the batch and the root rolls it back).
     */
    @SuppressWarnings("unchecked") // the handler was looked up for the key's type
    static boolean insertTransactional(ResourceStorage<?> storage, StoredKey<?> key, long need,
            TransactionContext root) {
        return ((ResourceStorage<Object>) storage).insert(key.key(), need, root) == need;
    }

    /** Whether a handler without transactions promises to take all {@code need} of {@code key}. */
    @SuppressWarnings("unchecked") // see above
    static boolean promises(ResourceStorage<?> storage, StoredKey<?> key, long need, TransactionContext root) {
        return storage.simulates() && ((ResourceStorage<Object>) storage).simulateInsert(key.key(), need, root) >= need;
    }

    /**
     * Carries out the inserts into handlers without transactions, last, after every other input went in as part of
     * {@code root}: {@code storages[i]} is null for every input that is not one of them. Returns {@link #WHOLE} when
     * every input went in, {@link #SHORT} when some went in short and could not all be taken back (the batch stays
     * pushed and the caller commits {@code root}), {@link #REFUSED} when the batch is refused (the caller rolls
     * {@code root} back, and nothing foreign remains in the machine).
     */
    @SuppressWarnings("unchecked") // see above
    static int insertForeign(@Nullable ResourceStorage<?>[] storages, StoredKey<?>[] keys, long[] needs,
            @Nullable NetworkState network, TransactionContext root) {
        long[] done = new long[keys.length];
        int shortAt = -1;
        for (int i = 0; i < keys.length; i++) {
            ResourceStorage<Object> storage = (ResourceStorage<Object>) storages[i];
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
            return WHOLE;
        }
        // A simulation promised more than the insert took: take back what went in, newest first.
        long stranded = 0;
        for (int i = shortAt; i >= 0; i--) {
            ResourceStorage<Object> storage = (ResourceStorage<Object>) storages[i];
            if (storage != null && done[i] > 0) {
                done[i] -= Math.clamp(storage.extract(keys[i].key(), done[i], root), 0, done[i]);
                stranded += done[i];
            }
        }
        if (stranded == 0) {
            return REFUSED;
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
        return SHORT;
    }

    /**
     * One pull operation through {@link ResourceMoves#pull}: up to {@code amount} of {@code key} out of {@code source}
     * into the network; returns what moved, 0 when nothing did (the source has none or gave none, or the network cannot
     * operate now), or -1 when the source holds some and the network takes none of it (storage is full for it).
     */
    static long pull(ResourceStorage<?> source, StoredKey<?> key, long amount, StorageTransfer transfer) {
        long moved = pullAs(source, key, amount, transfer);
        if (moved > 0) {
            return moved;
        }
        return transfer.canOperate() && holds(source, key) && refuses(key, transfer) ? -1 : 0;
    }

    @SuppressWarnings("unchecked") // the handler was looked up for the key's type
    private static <K> long pullAs(ResourceStorage<K> source, StoredKey<?> key, long amount, StorageTransfer transfer) {
        return ResourceMoves.pull(source, key, (K) key.key(), amount, transfer);
    }

    /** Whether the network takes none of {@code key} now; asks in a transaction that rolls back. */
    private static boolean refuses(StoredKey<?> key, StorageTransfer transfer) {
        try (Transaction probe = Transaction.openRoot()) {
            return transfer.insert(key, 1, probe) <= 0;
        }
    }

    /** Whether {@code key} reaches a machine through this class: a stored type other than items and fluids. */
    static boolean handles(StoredKey<?> key) {
        return !StorageKeys.movable(key) && StorageKeys.storable(key);
    }
}
