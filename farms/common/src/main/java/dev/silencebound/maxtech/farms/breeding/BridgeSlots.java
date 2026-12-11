package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The Gene Bridge's canister and offspring slots as a vanilla {@link Container}, for the screen's real slots
 * ({@link GeneBridgeMenu}). Reads and writes go straight to the {@link ItemSlots}, which wake the bridge; a slot
 * holding an unknown item takes nothing. Server thread.
 */
final class BridgeSlots implements Container {
    private final GeneBridgeBlockEntity bridge;
    private final ItemSlots slots;

    BridgeSlots(GeneBridgeBlockEntity bridge) {
        this.bridge = bridge;
        this.slots = bridge.slots();
    }

    @Override
    public int getContainerSize() {
        return slots.size();
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < slots.size(); i++) {
            if (!slots.stack(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return bridge.isRemoved() ? ItemStack.EMPTY : slots.stack(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack stack = getItem(slot);
        if (stack.isEmpty() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        int taken = Math.min(amount, stack.getCount());
        ItemStack out = stack.copyWithCount(taken);
        slots.set(slot, stack.getCount() == taken ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - taken));
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack stack = getItem(slot).copy();
        if (!stack.isEmpty()) {
            slots.set(slot, ItemStack.EMPTY);
        }
        return stack;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (!bridge.isRemoved()) {
            slots.set(slot, stack);
        }
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return !bridge.isRemoved() && !slots.unknown(slot) && slots.accepts(slot, stack);
    }

    @Override
    public void setChanged() {
        bridge.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return !bridge.isRemoved();
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < slots.size(); i++) {
            slots.set(i, ItemStack.EMPTY);
        }
    }
}
