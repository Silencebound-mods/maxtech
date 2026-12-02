package dev.silencebound.maxtech.storage.terminal;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

// PLATFORM-LEAK: player transfers run in NeoForge transactions, like every Storage transfer (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;

/**
 * The terminal's container items for types other than items and fluids (a Mekanism chemical tank, say), reached through
 * the type's bridge ({@link ResourceLookup#item}): a click with one on an entry fills it from the source, a right click
 * empties it into the source. A container without transactions changes last, the source's side in a nested transaction,
 * and the source keeps exactly what the container really moved (Lib's foreign-last rule); such a container is used only
 * as a stack of one, since it changes the stack itself. Server thread, one root transaction per click.
 */
final class ResourceContainers {
    private static final Logger LOGGER = LogUtils.getLogger();

    private ResourceContainers() {
    }

    /** Fills {@code container} (the carried stack) from {@code from}'s {@code key}; whether anything moved. */
    static <K> boolean fill(TerminalSource from, ItemStack container, StoredKey<K> key, long stored) {
        ResourceStorage<K> target = storage(key.type(), container);
        if (target == null || stored <= 0) {
            return false;
        }
        try (Transaction root = Transaction.openRoot()) {
            long moved = target.transactional()
                    ? fillTransactional(from, target, key, stored, root)
                    : fillForeign(from, target, key, stored, root);
            if (moved <= 0) {
                return false;
            }
            root.commit();
            return true;
        }
    }

    /** Empties {@code container} (the carried stack) into {@code from}: the first type and key that moves. */
    static boolean empty(TerminalSource from, ItemStack container) {
        for (int i = 0; i < ResourceTypes.count(); i++) {
            ResourceType<?> kind = ResourceTypes.byIndex(i);
            if (kind != ResourceTypes.ITEM && kind != ResourceTypes.FLUID && emptyKind(from, container, kind)) {
                return true;
            }
        }
        return false;
    }

    private static <K> boolean emptyKind(TerminalSource from, ItemStack container, ResourceType<K> kind) {
        ResourceStorage<K> source = storage(kind, container);
        if (source == null) {
            return false;
        }
        for (int index = 0; index < source.size(); index++) {
            K resource = source.resourceAt(index);
            if (resource == null || source.amountAt(index) <= 0) {
                continue;
            }
            StoredKey<K> key = new StoredKey<>(kind, resource);
            if (!StorageKeys.storable(key)) {
                continue;
            }
            try (Transaction root = Transaction.openRoot()) {
                long moved = source.transactional()
                        ? emptyTransactional(from, source, key, root)
                        : emptyForeign(from, source, key, root);
                if (moved > 0) {
                    root.commit();
                    return true;
                }
            }
        }
        return false;
    }

    /** The type's storage in {@code container}; null when it has none or the stack holds more than one item. */
    private static <K> @Nullable ResourceStorage<K> storage(ResourceType<K> kind, ItemStack container) {
        if (container.isEmpty() || kind == ResourceTypes.ENERGY) {
            return null;
        }
        Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind(kind);
        if (lookup.isEmpty()) {
            return null;
        }
        ResourceStorage<K> storage = lookup.get().item(container).orElse(null);
        // Lib's item side changes the stack it is handed: never a stack of several, whose items would all change.
        return storage != null && container.getCount() == 1 ? storage : null;
    }

    private static <K> long fillTransactional(TerminalSource from, ResourceStorage<K> target, StoredKey<K> key,
            long amount, Transaction root) {
        long room = target.simulateInsert(key.key(), amount, root);
        long taken = room <= 0 ? 0 : from.extract(key, Math.min(room, amount), root);
        return taken > 0 && target.insert(key.key(), taken, root) == taken ? taken : 0;
    }

    private static <K> long emptyTransactional(TerminalSource from, ResourceStorage<K> source, StoredKey<K> key,
            Transaction root) {
        long available = source.simulateExtract(key.key(), Long.MAX_VALUE, root);
        long stored = available <= 0 ? 0 : from.insert(key, available, root);
        return stored > 0 && source.extract(key.key(), stored, root) == stored ? stored : 0;
    }

    /** The container cannot roll back: it changes last, after the source gave what it will take. */
    private static <K> long fillForeign(TerminalSource from, ResourceStorage<K> target, StoredKey<K> key, long amount,
            Transaction root) {
        long offer = Math.min(amount, target.simulateInsert(key.key(), amount, root));
        if (offer <= 0) {
            return 0;
        }
        long done;
        try (Transaction part = Transaction.open(root)) {
            long taken = from.extract(key, offer, part);
            if (taken <= 0) {
                return 0;
            }
            done = Math.clamp(target.insert(key.key(), taken, part), 0, taken);
            if (done == taken) {
                part.commit();
                return done;
            }
        }
        // The container took less than it simulated and the nested part rolled back: the source gives exactly that.
        return done > 0 ? payTaken(from, target, key, done, root) : 0;
    }

    /** The container cannot roll back: it changes last, after the source took what it will give. */
    private static <K> long emptyForeign(TerminalSource from, ResourceStorage<K> source, StoredKey<K> key,
            Transaction root) {
        long offer = source.simulateExtract(key.key(), Long.MAX_VALUE, root);
        if (offer <= 0) {
            return 0;
        }
        long done;
        try (Transaction part = Transaction.open(root)) {
            long put = from.insert(key, offer, part);
            if (put <= 0) {
                return 0;
            }
            done = Math.clamp(source.extract(key.key(), put, part), 0, put);
            if (done == put) {
                part.commit();
                return done;
            }
        }
        return done > 0 ? keepGiven(from, source, key, done, root) : 0;
    }

    /** After the container took {@code done}: the source gives it again, or the container gives back the rest. */
    private static <K> long payTaken(TerminalSource from, ResourceStorage<K> target, StoredKey<K> key, long done,
            TransactionContext root) {
        long again = Math.clamp(from.extract(key, done, root), 0, done);
        if (again < done) {
            long back = Math.clamp(target.extract(key.key(), done - again, root), 0, done - again);
            if (back < done - again) {
                LOGGER.error("Terminal: a container took {} of {}, the source gave {} and the container gave back {}",
                        done, key, again, back);
            }
        }
        return again;
    }

    /** After the container gave {@code done}: the source takes it again, or the container takes back the rest. */
    private static <K> long keepGiven(TerminalSource from, ResourceStorage<K> source, StoredKey<K> key, long done,
            TransactionContext root) {
        long again = Math.clamp(from.insert(key, done, root), 0, done);
        if (again < done) {
            long back = Math.clamp(source.insert(key.key(), done - again, root), 0, done - again);
            if (back < done - again) {
                LOGGER.error("Terminal: a container gave {} of {}, the source took {} and the container took back {}",
                        done, key, again, back);
            }
        }
        return again;
    }
}
