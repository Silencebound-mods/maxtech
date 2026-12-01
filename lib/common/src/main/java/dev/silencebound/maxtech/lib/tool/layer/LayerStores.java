package dev.silencebound.maxtech.lib.tool.layer;

import dev.silencebound.maxtech.lib.api.conduit.layer.ConduitLayers;
import dev.silencebound.maxtech.lib.api.conduit.layer.LayerSource;
import dev.silencebound.maxtech.lib.api.conduit.layer.LayerStore;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Finds the {@link LayerStore} a layer use draws from, and hands back what a store does not take. Server thread. */
final class LayerStores {
    private LayerStores() {
    }

    /**
     * The store of the first source {@code layer} is linked to, the player's inventory when it is linked to none, or
     * null when its source is out of reach.
     */
    static @Nullable LayerStore resolve(ServerPlayer player, ItemStack layer) {
        for (LayerSource source : ConduitLayers.sources()) {
            if (source.links(layer)) {
                return source.open(player, layer).orElse(null);
            }
        }
        return new InventoryStore(player);
    }

    /** Whether {@code layer} is linked to any source. */
    static boolean linked(ItemStack layer) {
        for (LayerSource source : ConduitLayers.sources()) {
            if (source.links(layer)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Puts {@code amount} of {@code item} into {@code store}, and what it does not take into the player's inventory.
     */
    static void giveAll(LayerStore store, Player player, ItemKey item, int amount) {
        if (amount <= 0) {
            return;
        }
        int rest = amount - store.give(item, amount);
        toInventory(player, item, rest);
    }

    /** Puts {@code amount} of {@code item} into the player's inventory; what does not fit drops at the player. */
    static void toInventory(Player player, ItemKey item, int amount) {
        int rest = amount;
        int max = Math.max(1, item.item().getDefaultMaxStackSize());
        while (rest > 0) {
            int count = Math.min(rest, max);
            player.getInventory().placeItemBackInInventory(item.toStack(count));
            rest -= count;
        }
    }

    /** Takes {@code item} first from {@code store}, then from the player's inventory; returns how many were taken. */
    static int takeAnywhere(LayerStore store, Player player, ItemKey item, int amount) {
        int taken = store.take(item, amount);
        if (taken < amount && !(store instanceof InventoryStore)) {
            taken += new InventoryStore(player).take(item, amount - taken);
        }
        return taken;
    }

    /** The player's main inventory, offhand and armour, matched by item and components. */
    static final class InventoryStore implements LayerStore {
        private final Player player;

        InventoryStore(Player player) {
            this.player = player;
        }

        @Override
        public long count(ItemKey item) {
            Inventory inventory = player.getInventory();
            long count = 0;
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (!stack.isEmpty() && ItemKey.of(stack).equals(item)) {
                    count += stack.getCount();
                }
            }
            return count;
        }

        @Override
        public int take(ItemKey item, int amount) {
            Inventory inventory = player.getInventory();
            int taken = 0;
            for (int i = 0; i < inventory.getContainerSize() && taken < amount; i++) {
                ItemStack stack = inventory.getItem(i);
                if (!stack.isEmpty() && ItemKey.of(stack).equals(item)) {
                    int count = Math.min(stack.getCount(), amount - taken);
                    stack.shrink(count);
                    taken += count;
                }
            }
            if (taken > 0) {
                inventory.setChanged();
            }
            return taken;
        }

        @Override
        public int give(ItemKey item, int amount) {
            toInventory(player, item, amount);
            return amount;
        }
    }
}
