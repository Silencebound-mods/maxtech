package dev.silencebound.maxtech.storage.neoforge.compat.constructionwand;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkSupply;
import nadiendev.constructionwand.ConstructionWand;
import nadiendev.constructionwand.api.IContainerHandler;
import nadiendev.constructionwand.containers.ContainerTrace;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A bound pocket uplink as a Construction Wand container: counts and takes the wand's block item in the network the
 * uplink reaches for the wand's player ({@link UplinkSupply}). On the client, and for an uplink out of reach, it holds
 * nothing. The uplink's item handler for Building Gadgets is not there for the wand's own capability handler, so the
 * wand always comes here.
 */
public final class UplinkContainerHandler implements IContainerHandler {
    private UplinkContainerHandler() {
    }

    /** Adds the handler to the wand's list; main thread, after the wand's common setup. */
    static void register() {
        ConstructionWand.instance.containerManager.register(new UplinkContainerHandler());
    }

    @Override
    public boolean matches(Player player, ItemStack itemStack, ItemStack inventoryStack) {
        return inventoryStack.getItem() instanceof PocketUplinkItem
                && inventoryStack.has(ModDataComponents.WIRELESS_LINK.get());
    }

    @Override
    public int countItems(Player player, ContainerTrace trace, ItemStack itemStack, ItemStack inventoryStack) {
        if (!(player instanceof ServerPlayer server)) {
            return 0;
        }
        NetworkState network = UplinkSupply.network(server, inventoryStack);
        if (network == null) {
            return 0;
        }
        // Ignores energy and the bridge's surcharge: a take that falls short makes the wand take the block back.
        return (int) Math.min(Integer.MAX_VALUE, network.amount(network.kindKey(ItemKey.of(itemStack))));
    }

    @Override
    public int useItems(Player player, ContainerTrace trace, ItemStack itemStack, ItemStack inventoryStack, int count) {
        if (count <= 0 || !(player instanceof ServerPlayer server)) {
            return count;
        }
        NetworkState network = UplinkSupply.network(server, inventoryStack);
        if (network == null) {
            return count;
        }
        long taken = UplinkSupply.take(server, inventoryStack, network, ItemKey.of(itemStack), count, false);
        return count - (int) taken;
    }
}
