package dev.silencebound.maxtech.storage.network;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.Encoder;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.resource.Resource;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Conversions between the {@link StoredKey}s Storage's network and providers speak (ADR-0017), the item and fluid keys
 * inside them and NeoForge's transfer resources. Pure; any thread.
 */
public final class StorageKeys {
    private static final ResourceLocation SOURCE_ID = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "ars_source");

    /**
     * {@link StoredKey#CODEC} for Storage's saves, reading keys saved before they were stored keys too: a
     * {@code StackKey.CODEC} tag (its {@code kind} is {@code item} or {@code fluid}) reads as its stored key, which a
     * plain {@link StoredKey#CODEC} would read as an unknown resource of kind {@code minecraft:item}. Writes stored
     * keys. A key of a kind no loaded mod registers reads as an unknown resource and writes back unchanged.
     */
    public static final Codec<StoredKey<?>> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<Pair<StoredKey<?>, T>> decode(DynamicOps<T> ops, T input) {
            return StoredKey.CODEC.decode(ops, current(ops, input));
        }

        @Override
        public <T> DataResult<T> encode(StoredKey<?> key, DynamicOps<T> ops, T prefix) {
            return StoredKey.CODEC.encode(key, ops, prefix);
        }

        @Override
        public String toString() {
            return "StorageKeys.CODEC";
        }
    };

    /**
     * An item or fluid stored key in {@code StackKey.CODEC}'s format ({@code kind} {@code item} or {@code fluid}), for
     * the saves and item components that kept that format when Storage moved to stored keys. Encoding a key of another
     * kind is an error.
     */
    public static final Codec<StoredKey<?>> STACK_FORMAT = StackKey.CODEC.flatComapMap(StorageKeys::ofStack,
            key -> key.key() instanceof StackKey stack
                    ? DataResult.success(stack)
                    : DataResult.error(() -> "Not an item or fluid key: " + key.typeId()));

    /**
     * Any key, with items and fluids still in {@link #STACK_FORMAT} (so their saves stay byte for byte as before) and
     * every other kind in {@link StoredKey#CODEC}'s; reads both, and keys saved in either format, through
     * {@link #CODEC}.
     */
    public static final Codec<StoredKey<?>> STACK_OR_KIND_FORMAT = Codec.of(new Encoder<StoredKey<?>>() {
        @Override
        public <T> DataResult<T> encode(StoredKey<?> key, DynamicOps<T> ops, T prefix) {
            return (movable(key) ? STACK_FORMAT : StoredKey.CODEC).encode(key, ops, prefix);
        }
    }, CODEC, "StorageKeys.STACK_OR_KIND_FORMAT");

    /**
     * An item or fluid stored key in {@code StackKey.STREAM_CODEC}'s format, for payloads that kept it. Encoding a key
     * of another kind throws.
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> STACK_STREAM_FORMAT = StackKey.STREAM_CODEC
            .map(StorageKeys::ofStack, key -> {
                if (key.key() instanceof StackKey stack) {
                    return stack;
                }
                throw new IllegalArgumentException("Not an item or fluid key: " + key.typeId());
            });

    /**
     * {@link #STACK_STREAM_FORMAT} for payloads to a client that may carry any stored key: items and fluids write the
     * same bytes as before (a kind byte 0 or 1, then the key), every other kind a byte 2 and
     * {@link StoredKey#CLIENTBOUND_STREAM_CODEC}. Encoding energy or an unknown resource throws.
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> STACK_OR_KIND_TO_CLIENT = stackOrKind(
            StoredKey.CLIENTBOUND_STREAM_CODEC);

    /**
     * {@link #STACK_OR_KIND_TO_CLIENT} for payloads a client sends, with {@link StoredKey#SERVERBOUND_STREAM_CODEC}.
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> STACK_OR_KIND_TO_SERVER = stackOrKind(
            StoredKey.SERVERBOUND_STREAM_CODEC);

    /** The kind byte after the stack key format's 0 (item) and 1 (fluid): a key of another kind follows. */
    private static final byte OTHER_KIND = 2;

    private StorageKeys() {
    }

    private static StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> stackOrKind(
            StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> other) {
        return new StreamCodec<>() {
            @Override
            public StoredKey<?> decode(RegistryFriendlyByteBuf buffer) {
                byte kind = buffer.getByte(buffer.readerIndex());
                if (kind != OTHER_KIND) {
                    return STACK_STREAM_FORMAT.decode(buffer);
                }
                buffer.readByte();
                return other.decode(buffer);
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buffer, StoredKey<?> key) {
                if (movable(key)) {
                    STACK_STREAM_FORMAT.encode(buffer, key);
                } else if (storable(key)) {
                    buffer.writeByte(OTHER_KIND);
                    other.encode(buffer, key);
                } else {
                    throw new IllegalArgumentException("Not a stored key: " + key.typeId());
                }
            }
        };
    }

    private static StoredKey<?> ofStack(StackKey key) {
        return switch (key) {
            case ItemKey item -> of(item);
            case FluidKey fluid -> of(fluid);
        };
    }

    /** {@code saved} in the stored key format; see {@link StorageSaveFormats#stackKeyToStoredKey}. */
    // stackKeyToStoredKey returns its argument itself when nothing changed.
    @SuppressWarnings("ReferenceEquality")
    private static <T> T current(DynamicOps<T> ops, T saved) {
        if (ops.convertTo(NbtOps.INSTANCE, saved) instanceof CompoundTag compound) {
            CompoundTag current = StorageSaveFormats.stackKeyToStoredKey(compound);
            if (current != compound) {
                return NbtOps.INSTANCE.convertTo(ops, current);
            }
        }
        return saved;
    }

    /** The stored key of an item key. Allocates: hot paths look the interned key up instead. */
    public static StoredKey<ItemKey> of(ItemKey key) {
        return new StoredKey<>(ResourceTypes.ITEM, key);
    }

    /** The stored key of a fluid key. Allocates: hot paths look the interned key up instead. */
    public static StoredKey<FluidKey> of(FluidKey key) {
        return new StoredKey<>(ResourceTypes.FLUID, key);
    }

    /**
     * The stored key of {@code key}, an {@code ItemKey} or a {@code FluidKey}; throws for any other object. Allocates,
     * for caches keyed by the item or fluid key.
     */
    public static StoredKey<?> wrap(Object key) {
        return switch (key) {
            case ItemKey item -> of(item);
            case FluidKey fluid -> of(fluid);
            default -> throw new IllegalArgumentException("Not an item or fluid key: " + key);
        };
    }

    /**
     * The stored key of an item or fluid resource. Allocates the key; a caller that moves it looks the network's
     * interned key up ({@link NetworkState#storedKey(Resource)}) or keeps the key for as long as the resource. Throws
     * for an empty resource or one of another kind.
     */
    public static StoredKey<?> of(Resource resource) {
        return switch (resource) {
            case ItemResource item -> new StoredKey<>(ResourceTypes.ITEM, StackKeys.of(item));
            case FluidResource fluid -> new StoredKey<>(ResourceTypes.FLUID, StackKeys.of(fluid));
            default -> throw new IllegalArgumentException("Not an item or fluid resource: " + resource);
        };
    }

    /** The item or fluid resource of {@code key}; {@code null} for every other kind. Allocates for keys with data. */
    public static @Nullable Resource resource(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> StackKeys.toResource(item);
            case FluidKey fluid -> StackKeys.toResource(fluid);
            default -> null;
        };
    }

    /** Whether {@code key} is an item or a fluid: the kinds the network stores and moves so far. */
    public static boolean movable(StoredKey<?> key) {
        return key.type() == ResourceTypes.ITEM || key.type() == ResourceTypes.FLUID;
    }

    /** The item key inside {@code key}; {@code null} for null and every other kind. */
    public static @Nullable ItemKey item(@Nullable StoredKey<?> key) {
        return key != null && key.key() instanceof ItemKey item ? item : null;
    }

    /**
     * The item or fluid of {@code key} without components, which fuzzy matches group variants by; the kind's own key
     * for every other kind.
     */
    public static Object base(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> item.item();
            case FluidKey fluid -> fluid.fluid();
            default -> key.key();
        };
    }

    /**
     * The kind's own key inside {@code key} (an {@code ItemKey}, a {@code FluidKey}, ...), for matching on its type;
     * null for null.
     */
    public static @Nullable Object inner(@Nullable StoredKey<?> key) {
        return key == null ? null : key.key();
    }

    /**
     * Whether {@code key} is an item or fluid key with components, which costs more to store (PRD 7.2, cell bytes);
     * false for every other kind.
     */
    public static boolean hasComponents(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> !item.components().isEmpty();
            case FluidKey fluid -> !fluid.components().isEmpty();
            default -> false;
        };
    }

    /**
     * Whether the network stores and moves {@code key} through its providers and devices' operations: items, fluids and
     * every other registered kind (Mekanism's chemicals, say), never energy (it moves through Lib's energy api) or an
     * unknown resource. Terminals, filters and patterns still take only {@link #movable} keys.
     */
    public static boolean storable(StoredKey<?> key) {
        ResourceType<?> kind = key.type();
        return kind == ResourceTypes.ITEM || kind == ResourceTypes.FLUID
                || (kind != ResourceTypes.ENERGY && !key.isUnknown());
    }

    /**
     * Whether moves of {@code kind} count like fluids for energy, rates and batches: a kind counted in parts of a
     * bucket (fluids, chemicals), not in single items.
     */
    public static boolean countsLikeFluid(ResourceType<?> kind) {
        return kind == ResourceTypes.FLUID || (kind != ResourceTypes.ITEM && kind.unit().perBucket() > 1);
    }

    /**
     * Units of {@code kind} that count as one item for energy, batches and port rates when it does not count like a
     * fluid: {@code network.energy.sourcePerUnit} for Ars Nouveau's Source, 1 for every other kind.
     */
    public static int itemScale(ResourceType<?> kind) {
        return kind.id().equals(SOURCE_ID) ? StorageServerConfig.ENERGY_SOURCE_PER_UNIT.getAsInt() : 1;
    }

    /** Whether energy for {@code kind} counts in portions ({@link #energyPortion}) rather than in single units. */
    public static boolean portioned(ResourceType<?> kind) {
        return countsLikeFluid(kind) || itemScale(kind) > 1;
    }

    /** Units of {@code kind} one energy unit pays for: {@code fluidMbPerUnit} for fluids, {@link #itemScale} else. */
    public static int energyPortion(ResourceType<?> kind) {
        return countsLikeFluid(kind) ? StorageServerConfig.ENERGY_FLUID_MB_PER_UNIT.getAsInt() : itemScale(kind);
    }

    /** Whether {@code key} is a fluid: moves of it count in mB for energy, rates and batches. */
    public static boolean fluid(StoredKey<?> key) {
        return key.type() == ResourceTypes.FLUID;
    }
}
