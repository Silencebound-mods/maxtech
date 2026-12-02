package dev.silencebound.maxtech.lib.api.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTags;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import io.netty.handler.codec.DecoderException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A tank input of a machine recipe: {@link #amount()} of one resource of any {@link ResourceType} (fluids, or another
 * mod's chemicals), taken from the machine's input tanks. It matches either one exact resource, components included, or
 * every resource of a type in a tag ({@code c:water}); a tag needs the type's {@link ResourceTags} test. Always
 * consumed. Immutable; safe from any thread.
 */
@ApiStatus.Experimental
public final class ResourceInput {
    /**
     * JSON form: {@code {"resource": <StoredKey>, "amount": n}} for one exact resource, or
     * {@code {"kind": "maxtech_lib:fluid", "tag": "c:water", "amount": n}} for a tag. Decoding fails, so the recipe is
     * logged and skipped, for an unknown type or resource, a type without tags, or an amount below 1.
     */
    public static final Codec<ResourceInput> CODEC = RecordCodecBuilder
            .<Raw>create(i -> i.group(ResourceLocation.CODEC.optionalFieldOf("kind").forGetter(Raw::kind),
                    ResourceLocation.CODEC.optionalFieldOf("tag").forGetter(Raw::tag),
                    StoredKey.CODEC.optionalFieldOf("resource").forGetter(Raw::resource),
                    Codec.LONG.fieldOf("amount").forGetter(Raw::amount)).apply(i, Raw::new))
            .flatXmap(ResourceInput::decode, input -> DataResult.success(input.raw()));

    /**
     * Network form, for syncing recipes to clients: the type id, the tag or the resource
     * ({@link StoredKey#CLIENTBOUND_STREAM_CODEC}), the amount. A type the client lacks, or one it has without a tag
     * test, decodes to an input that matches nothing rather than failing the sync.
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, ResourceInput> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ResourceInput decode(RegistryFriendlyByteBuf buffer) {
            ResourceLocation kindId = ResourceLocation.STREAM_CODEC.decode(buffer);
            Optional<ResourceLocation> tag = ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC).decode(buffer);
            StoredKey<?> resource = tag.isPresent() ? null : StoredKey.CLIENTBOUND_STREAM_CODEC.decode(buffer);
            long amount = ByteBufCodecs.VAR_LONG.decode(buffer);
            if (amount < 1) {
                throw new DecoderException("Resource input amount " + amount);
            }
            if (resource != null) {
                return new ResourceInput(resource.type(), resource.typeId(), null, resource, amount,
                        ResourceInput::never);
            }
            ResourceType<?> kind = ResourceTypes.byId(kindId).orElse(UnknownResource.TYPE);
            return new ResourceInput(kind, kindId, tag.get(), null, amount,
                    tagTest(kind, tag.get()).orElse(ResourceInput::never));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, ResourceInput input) {
            ResourceLocation.STREAM_CODEC.encode(buffer, input.kindId);
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC).encode(buffer, Optional.ofNullable(input.tag));
            if (input.resource != null) {
                StoredKey.CLIENTBOUND_STREAM_CODEC.encode(buffer, input.resource);
            }
            ByteBufCodecs.VAR_LONG.encode(buffer, input.amount);
        }
    };

    private final ResourceType<?> kind;
    private final ResourceLocation kindId;
    private final @Nullable ResourceLocation tag;
    private final @Nullable StoredKey<?> resource;
    private final long amount;
    private final Predicate<Object> inTag;

    private ResourceInput(ResourceType<?> kind, ResourceLocation kindId, @Nullable ResourceLocation tag,
            @Nullable StoredKey<?> resource, long amount, Predicate<Object> inTag) {
        this.kind = kind;
        this.kindId = kindId;
        this.tag = tag;
        this.resource = resource;
        this.amount = amount;
        this.inTag = inTag;
    }

    /**
     * {@code amount} of exactly {@code resource}, components included.
     *
     * @throws IllegalArgumentException
     *             if {@code resource} is unknown or {@code amount} is below 1
     */
    public static ResourceInput of(StoredKey<?> resource, long amount) {
        if (resource.isUnknown()) {
            throw new IllegalArgumentException("Resource input of an unknown resource " + resource.typeId());
        }
        checkAmount(amount);
        return new ResourceInput(resource.type(), resource.typeId(), null, resource, amount, ResourceInput::never);
    }

    /**
     * {@code amount} of any resource of {@code kind} in {@code tag}.
     *
     * @throws IllegalArgumentException
     *             if {@code kind} has no {@link ResourceTags} test or {@code amount} is below 1
     */
    public static ResourceInput tag(ResourceType<?> kind, ResourceLocation tag, long amount) {
        checkAmount(amount);
        Predicate<Object> test = tagTest(kind, tag)
                .orElseThrow(() -> new IllegalArgumentException(kind + " has no tag test in ResourceTags"));
        return new ResourceInput(kind, kind.id(), tag, null, amount, test);
    }

    /** The type every matching resource is of; {@link UnknownResource#TYPE} on a client that lacks it. */
    public ResourceType<?> kind() {
        return kind;
    }

    /** The tag this input matches by; empty for an exact resource. */
    public Optional<ResourceLocation> tag() {
        return Optional.ofNullable(tag);
    }

    /** The exact resource this input matches; empty for a tag. */
    public Optional<StoredKey<?>> resource() {
        return Optional.ofNullable(resource);
    }

    /** How much each run takes, in the type's unit (mB for fluids), at least 1. */
    public long amount() {
        return amount;
    }

    /** Whether {@code key} is a resource this input accepts; ignores amounts. Allocates nothing. */
    public boolean test(StoredKey<?> key) {
        if (resource != null) {
            return resource.equals(key);
        }
        return key.type() == kind && inTag.test(key.key());
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ResourceInput input && kindId.equals(input.kindId) && Objects.equals(tag, input.tag)
                && Objects.equals(resource, input.resource) && amount == input.amount;
    }

    @Override
    public int hashCode() {
        return Objects.hash(kindId, tag, resource, amount);
    }

    @Override
    public String toString() {
        return "ResourceInput[" + (resource != null ? resource : kindId + " #" + tag) + " x" + amount + "]";
    }

    @SuppressWarnings("unchecked") // the test only ever sees keys of its own type, see test(StoredKey)
    private static Optional<Predicate<Object>> tagTest(ResourceType<?> kind, ResourceLocation tag) {
        return ResourceTags.test((ResourceType<Object>) kind, tag);
    }

    /** The tag test of an exact input, or of a tag of a type the client lacks: nothing matches. */
    private static boolean never(Object key) {
        return false;
    }

    private static void checkAmount(long amount) {
        if (amount < 1) {
            throw new IllegalArgumentException("Resource input amount must be at least 1, was " + amount);
        }
    }

    private static DataResult<ResourceInput> decode(Raw raw) {
        if (raw.amount < 1) {
            return DataResult.error(() -> "Resource input amount must be at least 1, was " + raw.amount);
        }
        if (raw.resource.isPresent()) {
            StoredKey<?> resource = raw.resource.get();
            if (raw.kind.isPresent() || raw.tag.isPresent()) {
                return DataResult.error(() -> "Resource input has a resource and a kind or tag; use one");
            }
            if (resource.isUnknown()) {
                return DataResult.error(() -> "Unknown resource type " + resource.typeId());
            }
            return DataResult.success(of(resource, raw.amount));
        }
        if (raw.kind.isEmpty() || raw.tag.isEmpty()) {
            return DataResult.error(() -> "Resource input needs a resource, or a kind and a tag");
        }
        ResourceLocation kindId = raw.kind.get();
        Optional<ResourceType<?>> kind = ResourceTypes.byId(kindId);
        if (kind.isEmpty()) {
            return DataResult.error(() -> "Unknown resource type " + kindId);
        }
        if (!ResourceTags.supports(kind.get())) {
            return DataResult.error(() -> "Resource type " + kindId + " has no tags");
        }
        return DataResult.success(tag(kind.get(), raw.tag.get(), raw.amount));
    }

    private Raw raw() {
        return resource != null
                ? new Raw(Optional.empty(), Optional.empty(), Optional.of(resource), amount)
                : new Raw(Optional.of(kindId), Optional.ofNullable(tag), Optional.empty(), amount);
    }

    private record Raw(Optional<ResourceLocation> kind, Optional<ResourceLocation> tag, Optional<StoredKey<?>> resource,
            long amount) {
    }
}
