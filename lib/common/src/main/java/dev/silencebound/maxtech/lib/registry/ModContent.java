package dev.silencebound.maxtech.lib.registry;

import dev.silencebound.maxtech.lib.facade.FacadeContent;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerContent;

/**
 * Lib's framework registrations: the conduit block-entity type and data components, and no player-facing items or
 * worldgen except the shared conduit tools ADR-0014 allows: the facade ({@code FacadeContent}) and the conduit layer
 * ({@code ConduitLayerContent}). Lib's custom registries are created in {@code LibRegistrySetup}.
 */
public final class ModContent {
    private ModContent() {
    }

    /** Loads every registration class during mod construction so their entries are queued before registration runs. */
    public static void init() {
        ModBlockEntities.init();
        ModDataComponents.init();
        FacadeContent.init();
        ConduitLayerContent.init();
    }
}
