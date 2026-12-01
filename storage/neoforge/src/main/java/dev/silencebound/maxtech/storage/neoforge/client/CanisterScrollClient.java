package dev.silencebound.maxtech.storage.neoforge.client;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.tool.canister.CanisterSelect;
import dev.silencebound.maxtech.storage.tool.canister.NetworkCanisterItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;

/**
 * Picking a network canister's slot, client side: scrolling while sneaking with a canister of several slots in the main
 * hand steps its active slot ({@link CanisterSelect}) instead of the hotbar. The server checks the hand again.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID, value = Dist.CLIENT)
final class CanisterScrollClient {
    private CanisterScrollClient() {
    }

    @SubscribeEvent
    static void scroll(InputEvent.MouseScrollingEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        double delta = event.getScrollDeltaY();
        if (player == null || delta == 0 || !player.isShiftKeyDown() || player.isSpectator()
                || !(player.getMainHandItem().getItem() instanceof NetworkCanisterItem)
                || NetworkCanisterItem.contents(player.getMainHandItem()).slots().size() < 2) {
            return;
        }
        // Scrolling down moves to the next slot, as it moves to the next hotbar slot.
        CanisterSelect.send(delta < 0 ? 1 : -1);
        event.setCanceled(true);
    }
}
