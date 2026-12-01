package dev.silencebound.maxtech.lib.tool.layer;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * What the conduit layer's settings menu shows: the layer in one hand of the player who opened it. The menu stays open
 * while that player still holds a layer there. Server thread.
 *
 * @param player
 *            who opened the menu
 * @param hand
 *            the hand holding the layer
 */
public record LayerMenuHost(Player player, InteractionHand hand) {
    LayerSettings settings() {
        return ConduitLayerItem.settings(player.getItemInHand(hand));
    }

    void update(LayerSettings settings) {
        ItemStack layer = player.getItemInHand(hand);
        if (layer.getItem() instanceof ConduitLayerItem) {
            layer.set(ConduitLayerContent.SETTINGS.get(), settings);
        }
    }

    boolean heldBy(Player viewer) {
        return viewer.getUUID().equals(player.getUUID())
                && player.getItemInHand(hand).getItem() instanceof ConduitLayerItem;
    }
}
