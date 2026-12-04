package dev.silencebound.maxtech.storage;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.config.StorageClientConfig;
import dev.silencebound.maxtech.storage.config.StorageCommonConfig;
import dev.silencebound.maxtech.storage.config.StorageModules;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.guide.StorageGuideData;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.storage.logic.nodes.HologramActions;
import dev.silencebound.maxtech.storage.logic.nodes.HologramEvents;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.resources.ResourceLocation;

public final class MaxtechStorage {
    public static final String MOD_ID = "maxtech_storage";

    private MaxtechStorage() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** Called once from the loader entrypoint during mod construction. */
    public static void init() {
        Platform.get();
        StorageServerConfig.register();
        StorageCommonConfig.register();
        StorageClientConfig.register();
        // Logic node types go into Lib's logic registry now: it freezes at Lib's common setup.
        NodeTypes.init();
        StorageNodes.init();
        StorageActions.init();
        HologramActions.init();
        HologramEvents.init();
        ModContent.init();
        StorageModules.init();
        // The guide pages are GuideME's (drawn through Lib); their <Config> values come from the server config here.
        StorageGuideData.register();
    }
}
