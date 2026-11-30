package dev.silencebound.maxtech.lib.neoforge;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.gui.transfer.CraftingGridMenus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Drops Lib's per-player server state when a player logs out. */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
final class LibPlayerEvents {
    private LibPlayerEvents() {
    }

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CraftingGridMenus.forget(event.getEntity().getUUID());
    }
}
