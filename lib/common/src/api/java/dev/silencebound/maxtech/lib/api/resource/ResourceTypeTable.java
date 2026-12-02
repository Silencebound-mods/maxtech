package dev.silencebound.maxtech.lib.api.resource;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * The registered types behind {@link ResourceTypes}, separate so JUnit tests can build their own. Registration locks;
 * lookups read copy-on-write snapshots without locking.
 */
final class ResourceTypeTable {
    private volatile ResourceType<?>[] byIndex = new ResourceType<?>[0];
    private volatile Map<ResourceLocation, ResourceType<?>> byId = Map.of();
    private volatile boolean frozen;

    /** A type saved as its fields next to {@code kind}; refuses a field named {@code kind}. */
    <K> ResourceType<K> register(ResourceLocation id, MapCodec<K> fields,
            StreamCodec<RegistryFriendlyByteBuf, K> streamCodec, UnaryOperator<K> drawBase, AmountUnit unit) {
        if (fields.keys(NbtOps.INSTANCE).anyMatch(StringTag.valueOf(StoredKey.TYPE_FIELD)::equals)) {
            throw new IllegalArgumentException("Resource type " + id + " has a field named " + StoredKey.TYPE_FIELD
                    + ", which StoredKey saves the kind id in; rename the field or register a Codec, saved under "
                    + StoredKey.VALUE_FIELD);
        }
        return add(id, fields.codec(), fields, streamCodec, drawBase, unit);
    }

    /** A type saved under {@code value} next to {@code kind}. */
    <K> ResourceType<K> register(ResourceLocation id, Codec<K> codec,
            StreamCodec<RegistryFriendlyByteBuf, K> streamCodec, UnaryOperator<K> drawBase, AmountUnit unit) {
        return add(id, codec, codec.fieldOf(StoredKey.VALUE_FIELD), streamCodec, drawBase, unit);
    }

    private synchronized <K> ResourceType<K> add(ResourceLocation id, Codec<K> codec, MapCodec<K> fields,
            StreamCodec<RegistryFriendlyByteBuf, K> streamCodec, UnaryOperator<K> drawBase, AmountUnit unit) {
        if (frozen) {
            throw new IllegalStateException("Resource type " + id + " registered after common setup");
        }
        if (id.equals(UnknownResource.TYPE.id())) {
            throw new IllegalArgumentException("Resource type id " + id + " is reserved");
        }
        if (byId.containsKey(id)) {
            throw new IllegalArgumentException("Resource type " + id + " is already registered");
        }
        ResourceType<?>[] old = byIndex;
        ResourceType<K> kind = new ResourceType<>(id, codec, fields, streamCodec, drawBase, unit, old.length);
        ResourceType<?>[] grown = new ResourceType<?>[old.length + 1];
        System.arraycopy(old, 0, grown, 0, old.length);
        grown[old.length] = kind;
        Map<ResourceLocation, ResourceType<?>> ids = new HashMap<>(byId);
        ids.put(id, kind);
        byId = Map.copyOf(ids);
        byIndex = grown;
        return kind;
    }

    synchronized void freeze() {
        frozen = true;
    }

    boolean isFrozen() {
        return frozen;
    }

    Optional<ResourceType<?>> byId(ResourceLocation id) {
        return Optional.ofNullable(byId.get(id));
    }

    ResourceType<?> byIndex(int index) {
        ResourceType<?>[] kinds = byIndex;
        if (index < 0 || index >= kinds.length) {
            throw new IndexOutOfBoundsException("No resource type with index " + index + " of " + kinds.length);
        }
        return kinds[index];
    }

    int count() {
        return byIndex.length;
    }
}
