package dev.silencebound.maxtech.storage.neoforge;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.showcase.Later;
import dev.silencebound.maxtech.storage.showcase.ShowcaseAliases;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Storage's showcase glue: the {@code /maxtech_storage showcase} aliases ({@link ShowcaseAliases}), the work stations
 * leave for later ticks ({@link Later}, three empty checks a tick without a build) and forgetting it when the server
 * stops. The stations themselves register during Storage's construction.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ShowcaseSetup {
    private ShowcaseSetup() {
    }

    @SubscribeEvent
    static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(ShowcaseAliases.build());
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        Later.tick();
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        Later.forget();
    }
}
