package dev.silencebound.maxtech.lib.api.resource;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * A key of any {@link ResourceType}, with its type, for holders that take more than one type (a tank, a gauge, conduit
 * contents). Equal when type and key are equal. Immutable; any thread.
 *
 * @param type
 *            the key's type; {@link UnknownResource#TYPE} for a type no loaded mod registers
 * @param key
 *            the key
 * @param <K>
 *            the key type
 */
@ApiStatus.Experimental
public record StoredKey<K>(ResourceType<K> type, K key) {
    /** Name of the field that holds the type id. */
    public static final String TYPE_FIELD = "kind";
    /**
     * Name of the field that holds the key of a type registered with a {@code Codec} rather than a {@code MapCodec}.
     */
    public static final String VALUE_FIELD = "value";

    /**
     * {@code {"kind": <kind id>, ...}}: the fields of a type registered with a {@code MapCodec} next to {@code kind},
     * the value of one registered with a {@code Codec} under {@code value}; see {@link ResourceTypes#register}. A type
     * no loaded mod registers decodes to an {@link UnknownResource} holding the whole saved value, which encodes back
     * unchanged. Lookups go through {@link ResourceTypes#byId}.
     */
    public static final Codec<StoredKey<?>> CODEC = codec(ResourceTypes::byId);

    /**
     * For keys the server sends: the type id, an {@code int} payload length, then the payload in the type's
     * {@link ResourceType#streamCodec()}. A receiver without the type skips the payload and gets an
     * {@link UnknownResource} whose tag holds only {@code kind}; an unknown resource is sent with length -1 and no
     * payload, and received the same way whether or not the client has the type. A payload read short or long fails
     * decoding.
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> CLIENTBOUND_STREAM_CODEC = streamCodec(
            ResourceTypes::byId, false);

    /**
     * For keys a client sends (filters, ghost slots): like {@link #CLIENTBOUND_STREAM_CODEC}, but an unknown resource
     * cannot be sent (an {@link EncoderException} on the client) and length -1 fails decoding on the server, so a
     * client cannot hand the server an unknown resource of a type the server has. A key of a type only the client has
     * still arrives as an {@link UnknownResource}.
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> SERVERBOUND_STREAM_CODEC = streamCodec(
            ResourceTypes::byId, true);

    /** Throws {@link NullPointerException} for a null type or key. */
    public StoredKey {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(key, "key");
    }

    /** The id saves and the network name this key's type by: the missing type's id for an unknown resource. */
    public ResourceLocation typeId() {
        return key instanceof UnknownResource unknown ? unknown.typeId() : type.id();
    }

    /** Whether this is an {@link UnknownResource}, which holders keep but never move. */
    public boolean isUnknown() {
        return type == UnknownResource.TYPE;
    }

    /** This key drawn as its base; see {@link ResourceType#drawBase}. Returns this key when nothing changes. */
    public StoredKey<K> drawBase() {
        K base = type.drawBase(key);
        return base.equals(key) ? this : new StoredKey<>(type, base);
    }

    /** The key as {@code K2} if it is of {@code wanted}, else empty. */
    @SuppressWarnings("unchecked") // a key of `wanted` is a K2
    public <K2> Optional<K2> as(ResourceType<K2> wanted) {
        return type == wanted ? Optional.of((K2) key) : Optional.empty();
    }

    static Codec<StoredKey<?>> codec(Function<ResourceLocation, Optional<ResourceType<?>>> lookup) {
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<StoredKey<?>, T>> decode(DynamicOps<T> ops, T input) {
                return ops.getMap(input).flatMap(map -> {
                    T kindValue = map.get(TYPE_FIELD);
                    if (kindValue == null) {
                        return DataResult.error(() -> "No " + TYPE_FIELD + " in " + input);
                    }
                    return ResourceLocation.CODEC.parse(ops, kindValue).flatMap(id -> {
                        Optional<ResourceType<?>> type = lookup.apply(id);
                        return type.isPresent()
                                ? decodeKnown(type.get(), ops, map)
                                : UnknownResource.TYPE.codec().parse(ops, input).map(StoredKey::unknown);
                    });
                }).map(key -> Pair.of(key, ops.empty()));
            }

            @Override
            public <T> DataResult<T> encode(StoredKey<?> key, DynamicOps<T> ops, T prefix) {
                return encodeKey(key, ops, prefix);
            }

            @Override
            public String toString() {
                return "StoredKey";
            }
        };
    }

    static StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> streamCodec(
            Function<ResourceLocation, Optional<ResourceType<?>>> lookup, boolean serverbound) {
        return new StreamCodec<>() {
            @Override
            public StoredKey<?> decode(RegistryFriendlyByteBuf buffer) {
                ResourceLocation id = ResourceLocation.STREAM_CODEC.decode(buffer);
                int length = buffer.readInt();
                if (length == -1) {
                    if (serverbound) {
                        throw new DecoderException("Unknown resource of kind " + id + " sent to the server");
                    }
                    return UnknownResource.received(id);
                }
                if (length < 0 || length > buffer.readableBytes()) {
                    throw new DecoderException("Resource of kind " + id + " has a bad length " + length);
                }
                Optional<ResourceType<?>> type = lookup.apply(id);
                if (type.isEmpty()) {
                    buffer.skipBytes(length);
                    return UnknownResource.received(id);
                }
                int start = buffer.readerIndex();
                StoredKey<?> key = decodeKnown(type.get(), buffer);
                int read = buffer.readerIndex() - start;
                if (read != length) {
                    throw new DecoderException("Resource of kind " + id + " read " + read + " of " + length + " bytes");
                }
                return key;
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buffer, StoredKey<?> key) {
                ResourceLocation.STREAM_CODEC.encode(buffer, key.typeId());
                if (key.isUnknown()) {
                    if (serverbound) {
                        throw new EncoderException("Unknown resource of kind " + key.typeId() + " sent to the server");
                    }
                    buffer.writeInt(-1);
                    return;
                }
                int lengthAt = buffer.writerIndex();
                buffer.writeInt(0);
                encodePayload(buffer, key);
                buffer.setInt(lengthAt, buffer.writerIndex() - lengthAt - Integer.BYTES);
            }
        };
    }

    private static StoredKey<UnknownResource> unknown(UnknownResource resource) {
        return new StoredKey<>(UnknownResource.TYPE, resource);
    }

    private static <K, T> DataResult<StoredKey<?>> decodeKnown(ResourceType<K> type, DynamicOps<T> ops,
            MapLike<T> map) {
        return type.fields().decode(ops, map).map(key -> new StoredKey<>(type, key));
    }

    private static <K, T> DataResult<T> encodeKey(StoredKey<K> key, DynamicOps<T> ops, T prefix) {
        ResourceType<K> type = key.type();
        if (type == UnknownResource.TYPE) {
            return type.codec().encode(key.key(), ops, prefix);
        }
        RecordBuilder<T> fields = type.fields().encode(key.key(), ops, ops.mapBuilder());
        return fields.add(TYPE_FIELD, ops.createString(type.id().toString())).build(prefix);
    }

    private static <K> StoredKey<K> decodeKnown(ResourceType<K> type, RegistryFriendlyByteBuf buffer) {
        return new StoredKey<>(type, type.streamCodec().decode(buffer));
    }

    private static <K> void encodePayload(RegistryFriendlyByteBuf buffer, StoredKey<K> key) {
        key.type().streamCodec().encode(buffer, key.key());
    }
}
