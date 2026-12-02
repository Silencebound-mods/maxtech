package dev.silencebound.maxtech.lib.neoforge.compat.arsnouveau;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Ars Nouveau's Source as the resource type {@code maxtech_lib:ars_source}: one pool with no variants, like energy, so
 * the type has the one key {@link #INSTANCE} and amounts are Source units. Saved as just
 * {@code {"kind": "maxtech_lib:ars_source"}}. Load only with Ars Nouveau.
 */
public final class ArsSource {
    /** The type's id; mods that hold Source without compiling against Ars look the type up by it. */
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "ars_source");
    /** The only key: Source has no variants. */
    public static final ArsSource INSTANCE = new ArsSource();
    /** Source units, shown as {@code 1,250 Source}. */
    public static final AmountUnit UNIT = new AmountUnit("maxtech_lib.unit.ars_source", 1);

    private static volatile @Nullable ResourceType<ArsSource> type;

    private ArsSource() {
    }

    /**
     * Registers the type and its transfer bridge over Ars Nouveau's Source capability; Lib calls it once during its
     * construction, with Ars Nouveau loaded.
     */
    public static void register() {
        ResourceType<ArsSource> registered = ResourceTypes.register(ID, MapCodec.unit(INSTANCE),
                StreamCodec.<RegistryFriendlyByteBuf, ArsSource>unit(INSTANCE), key -> key, UNIT);
        ResourceBridges.register(registered, ArsSourceAccess.bridge());
        type = registered;
    }

    /** The type; throws {@link IllegalStateException} before {@link #register}. */
    static ResourceType<ArsSource> type() {
        ResourceType<ArsSource> registered = type;
        if (registered == null) {
            throw new IllegalStateException("The Ars Nouveau Source type is not registered");
        }
        return registered;
    }

    @Override
    public String toString() {
        return "ArsSource";
    }
}
