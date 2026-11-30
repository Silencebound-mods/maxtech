package dev.silencebound.maxtech.storage.cell;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.resource.KeyRegistry;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import org.jspecify.annotations.Nullable;

/**
 * The cells' shared key registry (ADR-0017): every key is a {@link KindKey}, interned once, and saved with
 * {@link KindKey#CODEC}. Cells hold every registered kind but energy (items, fluids, and chemicals from Lib's Mekanism
 * compat); which kinds one cell takes is its {@link CellType}'s choice. The network hands cells the interned kind keys
 * of its own index.
 *
 * <p>
 * Server thread only; the kind key lookups allocate nothing.
 */
final class CellKeys {
    private final KeyRegistry<KindKey<?>> registry = new KeyRegistry<>(CellKeys::base);

    /**
     * Whether cells can hold {@code key} now: a key of any registered kind but energy, which is for gauges and menu
     * values only (ADR-0017). Unknown resources (a removed mod's kind) and energy are kept as saved.
     */
    static boolean storable(KindKey<?> key) {
        return !key.isUnknown() && key.kind() != ResourceKinds.ENERGY;
    }

    /**
     * Reads one saved key. A key saved before cells used kind keys (a {@code StackKey.CODEC} tag, whose {@code kind} is
     * {@code item} or {@code fluid}) is read as its kind key; a key of a kind no loaded mod registers reads as an
     * unknown resource.
     */
    static <T> DataResult<KindKey<?>> decode(DynamicOps<T> ops, T saved) {
        return StorageKeys.CODEC.parse(ops, saved);
    }

    KeyRegistry<KindKey<?>> registry() {
        return registry;
    }

    /** The id of {@code key}, or -1 if it is not interned. */
    int id(KindKey<?> key) {
        return registry.id(key);
    }

    /** The id of {@code key}, interning it with a total of 0 if needed; {@code key} must be {@link #storable}. */
    int intern(KindKey<?> key) {
        if (!storable(key)) {
            throw new IllegalArgumentException("Cells cannot hold " + key);
        }
        return registry.intern(key);
    }

    /** The key with {@code id}, or {@code null} for an id not in use. */
    @Nullable
    KindKey<?> key(int id) {
        return registry.key(id);
    }

    /**
     * The key with {@code id} if cells can hold it ({@link #storable}), else {@code null}, also for an id not in use.
     */
    @Nullable
    KindKey<?> storedKey(int id) {
        KindKey<?> key = registry.key(id);
        return key != null && storable(key) ? key : null;
    }

    /** Releases every key whose total is 0 now; see {@link KeyRegistry#releaseUnused()}. */
    int releaseUnused() {
        return registry.releaseUnused();
    }

    private static Object base(KindKey<?> key) {
        return StorageKeys.base(key);
    }
}
