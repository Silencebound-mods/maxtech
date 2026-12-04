package dev.silencebound.maxtech.lib.neoforge;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.config.BalanceData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * Loader glue for datapack balance files: one server reload listener reads them for every preset config (server start
 * and {@code /reload}).
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
final class LibBalanceSetup {
    private LibBalanceSetup() {
    }

    @SubscribeEvent
    static void addReloadListeners(AddReloadListenerEvent event) {
        event.addListener(BalanceData.reloadListener());
    }
}
