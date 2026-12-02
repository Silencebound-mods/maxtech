package dev.silencebound.maxtech.lib.api.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.ApiStatus;

/**
 * A tank output of a machine recipe: {@code amount} of exactly {@code resource}, put into the machine's output tanks.
 * Always produced (chances are for item outputs only). Immutable; safe from any thread.
 *
 * @param resource
 *            what is produced; unknown only on a client that lacks the type (JSON refuses it), and then the recipe
 *            never runs there
 * @param amount
 *            how much per run, in the type's unit, at least 1
 */
@ApiStatus.Experimental
public record ResourceOutput(StoredKey<?> resource, long amount) {
    /**
     * JSON form: {@code {"resource": <StoredKey>, "amount": n}}. An unknown type or resource, or an amount below 1,
     * fails decoding, so the recipe is logged and skipped.
     */
    public static final Codec<ResourceOutput> CODEC = RecordCodecBuilder
            .<Raw>create(i -> i.group(StoredKey.CODEC.fieldOf("resource").forGetter(Raw::resource),
                    Codec.LONG.fieldOf("amount").forGetter(Raw::amount)).apply(i, Raw::new))
            .flatXmap(ResourceOutput::decode, output -> DataResult.success(new Raw(output.resource, output.amount)));
    /**
     * Network form: the resource ({@link StoredKey#CLIENTBOUND_STREAM_CODEC}), then the amount; an amount below 1 fails
     * with a {@link DecoderException}.
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, ResourceOutput> STREAM_CODEC = StreamCodec.composite(
            StoredKey.CLIENTBOUND_STREAM_CODEC, ResourceOutput::resource, ByteBufCodecs.VAR_LONG,
            ResourceOutput::amount, ResourceOutput::received);

    /** Throws {@link IllegalArgumentException} for an amount below 1. */
    public ResourceOutput {
        if (amount < 1) {
            throw new IllegalArgumentException("Resource output amount must be at least 1, was " + amount);
        }
    }

    private static ResourceOutput received(StoredKey<?> resource, long amount) {
        if (amount < 1) {
            throw new DecoderException("Resource output amount " + amount);
        }
        return new ResourceOutput(resource, amount);
    }

    private static DataResult<ResourceOutput> decode(Raw raw) {
        if (raw.resource.isUnknown()) {
            return DataResult.error(() -> "Unknown resource type " + raw.resource.typeId());
        }
        if (raw.amount < 1) {
            return DataResult.error(() -> "Resource output amount must be at least 1, was " + raw.amount);
        }
        return DataResult.success(new ResourceOutput(raw.resource, raw.amount));
    }

    private record Raw(StoredKey<?> resource, long amount) {
    }
}
