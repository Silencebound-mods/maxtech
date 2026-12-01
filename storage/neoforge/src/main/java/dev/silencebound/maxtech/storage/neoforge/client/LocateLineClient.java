package dev.silencebound.maxtech.storage.neoforge.client;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.terminal.client.LocateHighlights;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Moves the locate's lines with the player: each client tick, while a locate is showing, they are drawn again from the
 * player's position ({@link LocateHighlights}). One int check when none is. Client thread.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID, value = Dist.CLIENT)
final class LocateLineClient {
    private LocateLineClient() {
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!LocateHighlights.active()) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            LocateHighlights.stop();
            return;
        }
        // Below the eyes, so the line starts in view in first person.
        LocateHighlights.tick(player.getEyePosition().subtract(0.0, 0.5, 0.0));
    }
}
