package dev.silencebound.maxtech.farms.neoforge.dev;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.dev.Showcase;
import dev.silencebound.maxtech.farms.dev.ShowcaseCommand;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Registers {@code /maxtech_farms showcase} ({@link ShowcaseCommand}) in dev runs only: FML reports production for
 * every game started from a built jar, so players never see it.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class ShowcaseCommands {
    private ShowcaseCommands() {
    }

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        if (!FMLEnvironment.production) {
            event.getDispatcher().register(ShowcaseCommand.build());
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        Showcase.forget();
    }
}
