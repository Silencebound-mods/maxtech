package dev.silencebound.maxtech.storage.cell;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.resource.KeyRegistry;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import org.jspecify.annotations.Nullable;

/**
 * The cells' shared key registry (ADR-0017): every key is a {@link KindKey}, interned once, and saved with
 * {@link KindKey#CODEC}. Cells hold items and fluids only for now, so the registry also answers by {@link StackKey},
 * for the network side that still speaks it, without making a kind key per lookup: a second map finds the id of a stack
 * key, and {@link #stackKey} hands back the stack key inside an interned kind key.
 *
 * <p>
 * Server thread only; lookups allocate nothing.
 */
final class CellKeys {
    private final KeyRegistry<KindKey<?>> registry = new KeyRegistry<>(CellKeys::base);
    private final Object2IntOpenHashMap<StackKey> stackIds = new Object2IntOpenHashMap<>();
    /** By id, the stack key {@link #stackIds} holds it under, so a released id can be removed from that map. */
    private final ObjectArrayList<@Nullable StackKey> stackById = new ObjectArrayList<>();

    CellKeys() {
        stackIds.defaultReturnValue(-1);
        registry.onRelease(this::released);
    }

    /** The kind key of a stack key: an item or a fluid. Allocates; for interning and loading, not for lookups. */
    static KindKey<?> kindKey(StackKey key) {
        return switch (key) {
            case ItemKey item -> new KindKey<>(ResourceKinds.ITEM, item);
            case FluidKey fluid -> new KindKey<>(ResourceKinds.FLUID, fluid);
        };
    }

    /** Whether cells can hold {@code key} now: an item or a fluid. Keys of other kinds are kept as saved. */
    static boolean storable(KindKey<?> key) {
        return key.key() instanceof StackKey;
    }

    /**
     * Reads one saved key. A key saved before cells used kind keys (a {@link StackKey#CODEC} tag, whose {@code kind} is
     * {@code item} or {@code fluid}) is read as its kind key; a key of a kind no loaded mod registers reads as an
     * unknown resource.
     */
    static <T> DataResult<KindKey<?>> decode(DynamicOps<T> ops, T saved) {
        if (ops.convertTo(NbtOps.INSTANCE, saved) instanceof CompoundTag compound) {
            CompoundTag current = StorageSaveFormats.stackKeyToKindKey(compound);
            if (!current.equals(compound)) {
                return KindKey.CODEC.parse(ops, NbtOps.INSTANCE.convertTo(ops, current));
            }
        }
        return KindKey.CODEC.parse(ops, saved);
    }

    KeyRegistry<KindKey<?>> registry() {
        return registry;
    }

    /** The id of {@code key}, or -1 if it is not interned. */
    int id(StackKey key) {
        return stackIds.getInt(key);
    }

    /** The id of {@code key}, or -1 if it is not interned. */
    int id(KindKey<?> key) {
        return registry.id(key);
    }

    /** The id of {@code key}, interning it with a total of 0 if needed. */
    int intern(StackKey key) {
        int id = stackIds.getInt(key);
        return id >= 0 ? id : intern(kindKey(key));
    }

    /** The id of {@code key}, interning it with a total of 0 if needed; {@code key} must be {@link #storable}. */
    int intern(KindKey<?> key) {
        if (!(key.key() instanceof StackKey stack)) {
            throw new IllegalArgumentException("Cells hold items and fluids only, not " + key);
        }
        int id = registry.intern(key);
        if (stackById.size() <= id) {
            stackById.size(id + 1);
        }
        if (stackById.get(id) == null) {
            stackById.set(id, stack);
            stackIds.put(stack, id);
        }
        return id;
    }

    /** The key with {@code id}, or {@code null} for an id not in use. */
    @Nullable
    KindKey<?> key(int id) {
        return registry.key(id);
    }

    /** The stack key with {@code id}, or {@code null} for an id not in use. */
    @Nullable
    StackKey stackKey(int id) {
        return id >= 0 && id < stackById.size() ? stackById.get(id) : null;
    }

    /** Releases every key whose total is 0 now; see {@link KeyRegistry#releaseUnused()}. */
    int releaseUnused() {
        return registry.releaseUnused();
    }

    private void released(int id) {
        // A key interned through registry() directly has no entry here.
        StackKey stack = stackKey(id);
        if (stack != null) {
            stackIds.removeInt(stack);
            stackById.set(id, null);
        }
    }

    private static Object base(KindKey<?> key) {
        return key.key() instanceof StackKey stack ? stack.base() : key.key();
    }
}
