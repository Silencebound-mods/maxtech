package dev.silencebound.maxtech.storage.tool.layer;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.conduit.layer.ConduitLayers;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;

/**
 * Storage's part of Lib's cable layer ({@code maxtech_lib:conduit_layer}, which replaced Storage's own layer): the
 * layer's MU battery, the network a layer binds to ({@link NetworkLayerSource}) and the MU a run costs
 * ({@link EnergyLayerCost}), with their texts.
 */
public final class LayerContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".";
    private static final Registrar<DataComponentType<?>> COMPONENTS = Registrars.create(MaxtechStorage.MOD_ID,
            Registries.DATA_COMPONENT_TYPE);
    public static final String ENERGY_KEY = "tooltip." + PREFIX + "cable_layer.energy";
    public static final String NO_POWER_KEY = "message." + PREFIX + "cable_layer.no_power";

    /** MU in a cable layer. Synced for its charge bar and tooltip. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Integer>> ENERGY = COMPONENTS
            .register("layer_energy", () -> DataComponentType.<Integer>builder().persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT).build());

    static {
        ModContent.CONTENT.translation(ENERGY_KEY, "Energy: %s / %s MU");
        ModContent.CONTENT.translation(NO_POWER_KEY, "This run needs %s MU, the cable layer holds %s: charge it");
    }

    private LayerContent() {
    }

    /** Queues the component and hooks the network source and the MU cost into Lib's layer; mod construction. */
    public static void init() {
        ConduitLayers.registerSource(new NetworkLayerSource());
        ConduitLayers.registerCost(new EnergyLayerCost());
    }
}
