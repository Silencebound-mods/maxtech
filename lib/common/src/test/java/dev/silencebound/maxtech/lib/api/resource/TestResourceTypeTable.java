package dev.silencebound.maxtech.lib.api.resource;

import com.mojang.serialization.Codec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * A kind registry of its own for JUnit tests outside this package, which cannot load {@link ResourceTypes} (its
 * built-in kinds need registries).
 */
public final class TestResourceTypeTable {
    private final ResourceTypeTable table = new ResourceTypeTable();

    /**
     * A kind saved under {@code value}; see
     * {@link ResourceTypes#register(ResourceLocation, Codec, StreamCodec, java.util.function.UnaryOperator, AmountUnit)}.
     */
    public <K> ResourceType<K> register(ResourceLocation id, Codec<K> codec,
            StreamCodec<RegistryFriendlyByteBuf, K> streamCodec, AmountUnit unit) {
        return table.register(id, codec, streamCodec, key -> key, unit);
    }

    /** {@link StoredKey#CLIENTBOUND_STREAM_CODEC} over this table. */
    public StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> clientbound() {
        return StoredKey.streamCodec(table::byId, false);
    }
}
