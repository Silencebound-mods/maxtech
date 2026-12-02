package dev.silencebound.maxtech.storage.neoforge;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.record.Recordings;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Cancels a player's record-once recording when they log out (batch D decision 8). Server side. */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
final class RecordingLogout {
    private RecordingLogout() {
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Recordings.loggedOut(event.getEntity().getUUID());
    }
}
