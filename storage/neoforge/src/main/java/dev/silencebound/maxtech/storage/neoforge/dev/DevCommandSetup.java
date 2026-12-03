package dev.silencebound.maxtech.storage.neoforge.dev;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.dev.DevCommands;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Registers {@code /maxtech_storage scene} and {@code logic} ({@link DevCommands}) in dev runs only: FML reports
 * production for every game started from a built jar, so players never see them.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DevCommandSetup {
    private DevCommandSetup() {
    }

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        if (!FMLEnvironment.production) {
            event.getDispatcher().register(DevCommands.build());
        }
    }
}
