package dev.silencebound.maxtech.storage.neoforge.compat.ae2;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import java.util.HashMap;
import java.util.Map;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jspecify.annotations.Nullable;

/**
 * Converts between Storage's keys and AE2's. Items and fluids map one to one (same item or fluid, same component patch;
 * AE2 counts fluids in mB like Storage); other AE2 key types (from addons) have no Storage key and are left out.
 * Amounts need no conversion: both sides count in {@code long}.
 *
 * <p>
 * An instance caches what it converted, since AE2 asks the mounted Storage network for its whole contents every tick a
 * terminal is open and each conversion allocates a stack. The cache starts over past {@link #LIMIT} entries and lives
 * as long as its owner (one mount), so it never outlives a server. Server thread only.
 */
final class Ae2Keys {
    /** Entries per direction before the cache starts over. */
    static final int LIMIT = 8192;

    private final Map<StoredKey<?>, AEKey> toAe = new HashMap<>();
    private final Map<AEKey, StoredKey<?>> toStorage = new HashMap<>();

    /** AE2's key for {@code key}, or null for an empty one and for kinds other than items and fluids. Not cached. */
    static @Nullable AEKey ae(StoredKey<?> key) {
        return switch (key.key()) {
            // AE2 19 builds keys from stacks only (26.1's AE2 took transfer resources).
            case ItemKey item -> AEItemKey.of(item.toStack(1));
            case FluidKey fluid ->
                AEFluidKey.of(new FluidStack(fluid.fluid().builtInRegistryHolder(), 1, fluid.components()));
            default -> null;
        };
    }

    /** Storage's key for {@code key}, or null for a key type Storage does not hold. Not cached. */
    static @Nullable StoredKey<?> storage(AEKey key) {
        if (key instanceof AEItemKey item) {
            return new StoredKey<>(ResourceTypes.ITEM,
                    ItemKey.of(item.getItem(), item.getReadOnlyStack().getComponentsPatch()));
        }
        if (key instanceof AEFluidKey fluid) {
            return new StoredKey<>(ResourceTypes.FLUID,
                    FluidKey.of(fluid.getFluid(), fluid.toStack(1).getComponentsPatch()));
        }
        return null;
    }

    /** {@link #ae(StoredKey)}, cached. */
    @Nullable
    AEKey toAe(StoredKey<?> key) {
        AEKey cached = toAe.get(key);
        if (cached == null) {
            cached = ae(key);
            if (cached != null) {
                if (toAe.size() >= LIMIT) {
                    toAe.clear();
                }
                toAe.put(key, cached);
            }
        }
        return cached;
    }

    /** {@link #storage(AEKey)}, cached. */
    @Nullable
    StoredKey<?> toStorage(AEKey key) {
        StoredKey<?> cached = toStorage.get(key);
        if (cached == null) {
            cached = storage(key);
            if (cached != null) {
                if (toStorage.size() >= LIMIT) {
                    toStorage.clear();
                }
                toStorage.put(key, cached);
            }
        }
        return cached;
    }
}
