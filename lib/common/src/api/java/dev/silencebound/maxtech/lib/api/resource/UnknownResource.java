package dev.silencebound.maxtech.lib.api.resource;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * A saved resource of a type no loaded mod registers, usually because its mod was removed. It keeps the whole saved
 * tag, {@code kind} included, and saves it back unchanged, so the contents come back when the mod does. Holders mark it
 * as unknown, choose how its amount shows (its type's unit says nothing about the missing type), and never move it.
 * Immutable as long as nobody changes {@link #raw()}; any thread.
 *
 * <p>
 * Over the network only the type id is sent; a receiver gets a {@code raw} that holds only {@code kind}, which still
 * saves and loads as this type.
 *
 * @param typeId
 *            the id of the missing type
 * @param raw
 *            the saved tag as it was loaded, with {@code kind} naming the missing type
 */
@ApiStatus.Experimental
public record UnknownResource(ResourceLocation typeId, CompoundTag raw) {
    private static final Codec<UnknownResource> RAW_CODEC = new RawCodec();

    /**
     * The type of every unknown resource, {@code maxtech_lib:unknown}. Not registered: {@link ResourceTypes#byId} never
     * returns it, its {@link ResourceType#index()} is -1, and {@link StoredKey#CODEC} saves its keys from
     * {@link #raw()} under the missing type's id instead of its own. Its codec and its fields are both the whole saved
     * tag, type included.
     */
    public static final ResourceType<UnknownResource> TYPE = new ResourceType<>(
            ResourceLocation.fromNamespaceAndPath("maxtech_lib", "unknown"), RAW_CODEC,
            MapCodec.assumeMapUnsafe(RAW_CODEC),
            StreamCodec.of(UnknownResource::refuseEncode, UnknownResource::refuseDecode), key -> key, AmountUnit.ITEMS,
            -1);

    /**
     * Throws {@link NullPointerException} for a null type or tag and {@link IllegalArgumentException} when
     * {@code raw}'s {@code kind} is not {@code typeId}: without it the tag would save as nothing that loads.
     */
    public UnknownResource {
        Objects.requireNonNull(typeId, "typeId");
        Objects.requireNonNull(raw, "raw");
        if (!Objects.equals(ResourceLocation.tryParse(Nbt.getStringOr(raw, StoredKey.TYPE_FIELD, "")), typeId)) {
            throw new IllegalArgumentException(
                    "Unknown resource of kind " + typeId + " with a tag of kind " + raw.get(StoredKey.TYPE_FIELD));
        }
    }

    /** {@code raw} saved under the missing type {@code typeId}, as the key {@link StoredKey#CODEC} decodes it to. */
    public static StoredKey<UnknownResource> key(ResourceLocation typeId, CompoundTag raw) {
        return new StoredKey<>(TYPE, new UnknownResource(typeId, raw));
    }

    /** What a receiver gets for a type it does not have: a tag with only the type id. */
    static StoredKey<UnknownResource> received(ResourceLocation typeId) {
        CompoundTag raw = new CompoundTag();
        raw.putString(StoredKey.TYPE_FIELD, typeId.toString());
        return key(typeId, raw);
    }

    private static void refuseEncode(RegistryFriendlyByteBuf buffer, UnknownResource resource) {
        throw new EncoderException("Unknown resources are sent through StoredKey.CLIENTBOUND_STREAM_CODEC only");
    }

    private static UnknownResource refuseDecode(RegistryFriendlyByteBuf buffer) {
        throw new DecoderException("Unknown resources are received through StoredKey.CLIENTBOUND_STREAM_CODEC only");
    }

    /** The saved tag both ways; decoding reads the type id from the tag's {@code kind}. */
    private static final class RawCodec implements Codec<UnknownResource> {
        @Override
        public <T> DataResult<Pair<UnknownResource, T>> decode(DynamicOps<T> ops, T input) {
            return ops.getMap(input).flatMap(map -> {
                T typeId = map.get(StoredKey.TYPE_FIELD);
                if (typeId == null) {
                    return DataResult.error(() -> "No " + StoredKey.TYPE_FIELD + " in " + input);
                }
                return ResourceLocation.CODEC.parse(ops, typeId).flatMap(id -> {
                    if (!(ops.convertTo(NbtOps.INSTANCE, input) instanceof CompoundTag raw)) {
                        return DataResult.error(() -> "Not a compound: " + input);
                    }
                    return DataResult.success(Pair.of(new UnknownResource(id, raw), ops.empty()));
                });
            });
        }

        @Override
        public <T> DataResult<T> encode(UnknownResource resource, DynamicOps<T> ops, T prefix) {
            T saved = NbtOps.INSTANCE.convertTo(ops, resource.raw);
            return prefix.equals(ops.empty())
                    ? DataResult.success(saved)
                    : ops.getMap(saved).flatMap(map -> ops.mergeToMap(prefix, map));
        }
    }
}
