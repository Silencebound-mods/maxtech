package dev.silencebound.maxtech.storage.neoforge.compat.emi;

import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.stack.EmiStack;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.sync.ClientSyncedList;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import it.unimi.dsi.fastutil.ints.IntIterator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What EMI sees as the player's items while a storage terminal is open: the terminal's list (the network's stored
 * amounts) and the player's inventory, so EMI's craftable markers and missing-ingredient tint count the network. Built
 * again only when the terminal's list or the inventory changed, since EMI asks every frame. Client thread; one instance
 * per handler.
 */
final class TerminalInventory {
    private @Nullable ClientSyncedList<StoredKey<?>> list;
    private int version = -1;
    private int inventoryChanges = -1;
    private @Nullable EmiPlayerInventory cached;

    @SuppressWarnings("ReferenceEquality") // one client list object per open menu
    EmiPlayerInventory of(TerminalMenu menu, Player player) {
        ClientSyncedList<StoredKey<?>> current = menu.clientList();
        Inventory inventory = player.getInventory();
        EmiPlayerInventory built = cached;
        if (built == null || current != list || current.version() != version
                || inventory.getTimesChanged() != inventoryChanges) {
            list = current;
            version = current.version();
            inventoryChanges = inventory.getTimesChanged();
            built = new EmiPlayerInventory(stacks(current, inventory));
            cached = built;
        }
        return built;
    }

    private static List<EmiStack> stacks(ClientSyncedList<StoredKey<?>> list, Inventory inventory) {
        List<EmiStack> stacks = new ArrayList<>();
        for (IntIterator it = list.ids().iterator(); it.hasNext();) {
            int id = it.nextInt();
            Object key = StorageKeys.inner(list.entry(id));
            long count = list.count(id);
            if (key instanceof ItemKey item) {
                stacks.add(EmiStack.of(item.item(), item.components(), count));
            } else if (key instanceof FluidKey fluid) {
                stacks.add(EmiStack.of(fluid.fluid(), fluid.components(), count));
            }
        }
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                stacks.add(EmiStack.of(stack));
            }
        }
        return stacks;
    }
}
