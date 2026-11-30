package dev.silencebound.maxtech.storage.network;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.resource.Resource;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import org.jspecify.annotations.Nullable;

/**
 * Conversions between the {@link KindKey}s Storage's network and providers speak (ADR-0017) and the {@link StackKey}s
 * the code not moved yet still uses. The stack key adapters go when the last caller of them is moved (KindKey part e).
 * Pure; any thread.
 */
public final class StorageKeys {
    /**
     * {@link KindKey#CODEC} for Storage's saves, reading keys saved before they were kind keys too: a
     * {@link StackKey#CODEC} tag (its {@code kind} is {@code item} or {@code fluid}) reads as its kind key, which a
     * plain {@link KindKey#CODEC} would read as an unknown resource of kind {@code minecraft:item}. Writes kind keys. A
     * key of a kind no loaded mod registers reads as an unknown resource and writes back unchanged.
     */
    public static final Codec<KindKey<?>> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<Pair<KindKey<?>, T>> decode(DynamicOps<T> ops, T input) {
            return KindKey.CODEC.decode(ops, current(ops, input));
        }

        @Override
        public <T> DataResult<T> encode(KindKey<?> key, DynamicOps<T> ops, T prefix) {
            return KindKey.CODEC.encode(key, ops, prefix);
        }

        @Override
        public String toString() {
            return "StorageKeys.CODEC";
        }
    };

    private StorageKeys() {
    }

    /** {@code saved} in the kind key format; see {@link StorageSaveFormats#stackKeyToKindKey}. */
    // stackKeyToKindKey returns its argument itself when nothing changed.
    @SuppressWarnings("ReferenceEquality")
    private static <T> T current(DynamicOps<T> ops, T saved) {
        if (ops.convertTo(NbtOps.INSTANCE, saved) instanceof CompoundTag compound) {
            CompoundTag current = StorageSaveFormats.stackKeyToKindKey(compound);
            if (current != compound) {
                return NbtOps.INSTANCE.convertTo(ops, current);
            }
        }
        return saved;
    }

    /** The kind key of an item or fluid key. Allocates: hot paths look the interned key up instead. */
    public static KindKey<?> of(StackKey key) {
        return switch (key) {
            case ItemKey item -> new KindKey<>(ResourceKinds.ITEM, item);
            case FluidKey fluid -> new KindKey<>(ResourceKinds.FLUID, fluid);
        };
    }

    /**
     * The kind key of an item or fluid resource. Allocates the key; a caller that moves it looks the network's interned
     * key up ({@link NetworkState#kindKey(StackKey)}) or keeps the key for as long as the resource. Throws for an empty
     * resource or one of another kind.
     */
    public static KindKey<?> of(Resource resource) {
        return switch (resource) {
            case ItemResource item -> new KindKey<>(ResourceKinds.ITEM, StackKeys.of(item));
            case FluidResource fluid -> new KindKey<>(ResourceKinds.FLUID, StackKeys.of(fluid));
            default -> throw new IllegalArgumentException("Not an item or fluid resource: " + resource);
        };
    }

    /** The item or fluid resource of {@code key}; {@code null} for every other kind. Allocates for keys with data. */
    public static @Nullable Resource resource(KindKey<?> key) {
        return key.key() instanceof StackKey stack ? StackKeys.toResource(stack) : null;
    }

    /** Whether {@code key} is an item or a fluid: the kinds the network stores and moves so far. */
    public static boolean movable(KindKey<?> key) {
        return key.kind() == ResourceKinds.ITEM || key.kind() == ResourceKinds.FLUID;
    }

    /** The resource kind of a stack kind; an adapter until KindKey part e. */
    public static ResourceKind<?> kind(StackKey.Kind kind) {
        return kind == StackKey.Kind.FLUID ? ResourceKinds.FLUID : ResourceKinds.ITEM;
    }

    /** The stack kind operations of {@code kind} are paid and capped as: fluids as fluid, everything else as items. */
    public static StackKey.Kind stackKind(ResourceKind<?> kind) {
        return kind == ResourceKinds.FLUID ? StackKey.Kind.FLUID : StackKey.Kind.ITEM;
    }

    /** The item or fluid key inside {@code key}; {@code null} for every other kind, unknown resources included. */
    public static @Nullable StackKey stack(KindKey<?> key) {
        return key.key() instanceof StackKey stack ? stack : null;
    }

    /**
     * The item or fluid key inside {@code key}, for adapters only items and fluids reach (a plan's keys). Throws
     * {@link IllegalArgumentException} for every other kind.
     */
    public static StackKey requireStack(KindKey<?> key) {
        if (key.key() instanceof StackKey stack) {
            return stack;
        }
        throw new IllegalArgumentException("Not an item or fluid key: " + key.kindId());
    }

    /**
     * The kind's own key inside {@code key} (an {@code ItemKey}, a {@code FluidKey}, ...), for matching on its type;
     * null for null.
     */
    public static @Nullable Object inner(@Nullable KindKey<?> key) {
        return key == null ? null : key.key();
    }

    /** Whether {@code key} is a fluid: moves of it count in mB for energy, rates and batches. */
    public static boolean fluid(KindKey<?> key) {
        return key.kind() == ResourceKinds.FLUID;
    }

    /** The stack kind operations of {@code key} are paid and capped as: fluids as fluid, everything else as items. */
    public static StackKey.Kind stackKind(KindKey<?> key) {
        return fluid(key) ? StackKey.Kind.FLUID : StackKey.Kind.ITEM;
    }
}
