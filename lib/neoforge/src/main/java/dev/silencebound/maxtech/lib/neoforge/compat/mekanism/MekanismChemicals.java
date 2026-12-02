package dev.silencebound.maxtech.lib.neoforge.compat.mekanism;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.ResourceTags;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import io.netty.handler.codec.DecoderException;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

/**
 * Mekanism's chemicals (gases, infusion types, pigments and slurries, one {@link Chemical} type since Mekanism 10.7) as
 * the resource type {@code maxtech_lib:mekanism_chemical}: the key is the registered chemical itself (a registry
 * singleton, never the empty chemical), amounts are mB like Mekanism's. Saved as
 * {@code {"kind": "maxtech_lib:mekanism_chemical", "id": "mekanism:hydrogen"}}; a chemical that is no longer registered
 * fails to decode, like an item of a removed mod. Load only with Mekanism.
 */
public final class MekanismChemicals {
    /** The kind's id; mods that hold chemicals without compiling against Mekanism look the kind up by it. */
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "mekanism_chemical");

    /** {@code id}, a registered chemical; the empty chemical fails. */
    static final MapCodec<Chemical> MAP_CODEC = MekanismAPI.CHEMICAL_REGISTRY.byNameCodec().fieldOf("id")
            .validate(chemical -> isEmpty(chemical)
                    ? DataResult.error(() -> "Chemical key of the empty chemical")
                    : DataResult.success(chemical));
    /** The chemical's registry id; the empty chemical fails decoding. */
    static final StreamCodec<RegistryFriendlyByteBuf, Chemical> STREAM_CODEC = ByteBufCodecs
            .registry(MekanismAPI.CHEMICAL_REGISTRY_NAME).map(chemical -> {
                if (isEmpty(chemical)) {
                    throw new DecoderException("Chemical key of the empty chemical");
                }
                return chemical;
            }, chemical -> chemical);

    private static volatile @Nullable ResourceType<Chemical> kind;

    private MekanismChemicals() {
    }

    /**
     * Registers the kind, its tags and its transfer bridge over Mekanism's chemical capability; Lib calls it once
     * during its construction, with Mekanism loaded.
     */
    public static void register() {
        ResourceType<Chemical> registered = ResourceTypes.register(ID, MAP_CODEC, STREAM_CODEC, key -> key,
                AmountUnit.MILLIBUCKETS);
        ResourceTags.register(registered, tag -> {
            TagKey<Chemical> key = TagKey.create(MekanismAPI.CHEMICAL_REGISTRY_NAME, tag);
            return (Chemical chemical) -> MekanismAPI.CHEMICAL_REGISTRY.wrapAsHolder(chemical).is(key);
        });
        ResourceBridges.register(registered, MekanismChemicalAccess.bridge());
        kind = registered;
    }

    /** The kind; throws {@link IllegalStateException} before {@link #register}. */
    static ResourceType<Chemical> kind() {
        ResourceType<Chemical> registered = kind;
        if (registered == null) {
            throw new IllegalStateException("The Mekanism chemical kind is not registered");
        }
        return registered;
    }

    /** Whether {@code chemical} is Mekanism's empty chemical (or one not registered, which the registry maps to it). */
    static boolean isEmpty(Chemical chemical) {
        return MekanismAPI.EMPTY_CHEMICAL_KEY.location().equals(MekanismAPI.CHEMICAL_REGISTRY.getKey(chemical));
    }
}
