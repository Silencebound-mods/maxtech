package dev.silencebound.maxtech.lib.neoforge.compat.thaumaturge;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.ResourceTags;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.RegistryFixedCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

/**
 * Thaumaturge's essentia as the resource type {@code maxtech_lib:thaumaturge_essentia}: the key is the aspect's holder
 * in Thaumaturge's datapack registry ({@code thaumaturge:aspect}), so keys compare by the registry's own holders and
 * search finds their ids and tags; amounts are essentia units. Saved as
 * {@code {"kind": "maxtech_lib:thaumaturge_essentia", "id": "thaumaturge:aer"}} (needs registry-aware ops, as every
 * save has); an aspect a datapack no longer has fails to decode and is kept as an unknown entry. Load only with
 * Thaumaturge.
 */
public final class ThaumaturgeEssentia {
    /** The type's id; mods that hold essentia without compiling against Thaumaturge look the type up by it. */
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "thaumaturge_essentia");
    /** Essentia units, shown as {@code 250 essentia}. */
    public static final AmountUnit UNIT = new AmountUnit("maxtech_lib.unit.thaumaturge_essentia", 1);

    /** {@code id}, an aspect of the registry the ops can see. */
    static final MapCodec<Holder<IAspect>> MAP_CODEC = RegistryFixedCodec.create(IAspect.REGISTRY_KEY).fieldOf("id");
    /** The aspect by its network id; Thaumaturge syncs its aspect registry to clients. */
    static final StreamCodec<RegistryFriendlyByteBuf, Holder<IAspect>> STREAM_CODEC = ByteBufCodecs
            .holderRegistry(IAspect.REGISTRY_KEY);

    private static volatile @Nullable ResourceType<Holder<IAspect>> type;

    private ThaumaturgeEssentia() {
    }

    /**
     * Registers the type, its tags and its transfer bridge over Thaumaturge's essentia storage capability; Lib calls it
     * once during its construction, with Thaumaturge loaded.
     */
    public static void register() {
        ResourceType<Holder<IAspect>> registered = ResourceTypes.register(ID, MAP_CODEC, STREAM_CODEC, key -> key,
                UNIT);
        ResourceTags.register(registered, tag -> {
            TagKey<IAspect> key = TagKey.create(IAspect.REGISTRY_KEY, tag);
            return (Holder<IAspect> aspect) -> aspect.is(key);
        });
        ResourceBridges.register(registered, new EssentiaBridge());
        type = registered;
    }

    /** The type; throws {@link IllegalStateException} before {@link #register}. */
    static ResourceType<Holder<IAspect>> type() {
        ResourceType<Holder<IAspect>> registered = type;
        if (registered == null) {
            throw new IllegalStateException("The Thaumaturge essentia type is not registered");
        }
        return registered;
    }
}
