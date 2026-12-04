package dev.silencebound.maxtech.storage.neoforge;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.logic.controller.LogicEditing;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Ends a player's logic editor session when they log out (vanilla never calls the open menu's {@code removed} then), so
 * a rule they paused for debugging resumes. Server side.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
final class LogicEditorEvents {
    private LogicEditorEvents() {
    }

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LogicEditing.loggedOut(event.getEntity());
    }
}
