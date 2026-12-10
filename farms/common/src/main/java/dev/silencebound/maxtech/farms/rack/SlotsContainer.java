package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The controller's slots (upgrades, and a kind's cards and empties) as a vanilla {@link Container}, for the rack
 * screen's real slots ({@link RackMenu}). Reads and writes go straight to the {@link ItemSlots}, which tell the
 * controller; a slot holding an unknown item takes nothing. Server thread.
 */
public final class SlotsContainer implements Container {
    private final ItemSlots slots;
    private final RackController<?> controller;

    /** A container over {@code controller}'s slots. */
    public SlotsContainer(RackController<?> controller) {
        this.controller = controller;
        this.slots = controller.slots();
    }

    /**
     * Whether the controller is broken: its cards went out with its drop, and a screen still open on it must not hand
     * them out a second time.
     */
    private boolean gone() {
        return controller.isRemoved();
    }

    @Override
    public int getContainerSize() {
        return slots.size();
    }

    @Override
    public boolean isEmpty() {
        if (gone()) {
            return true;
        }
        for (int i = 0; i < slots.size(); i++) {
            if (!slots.stack(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return gone() ? ItemStack.EMPTY : slots.stack(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (gone()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slots.stack(slot);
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
        if (gone()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slots.stack(slot).copy();
        slots.set(slot, ItemStack.EMPTY);
        return stack;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (gone()) {
            return;
        }
        slots.set(slot, stack);
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return !gone() && !slots.unknown(slot) && slots.accepts(slot, stack);
    }

    @Override
    public void setChanged() {
        controller.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return !controller.isRemoved();
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < slots.size(); i++) {
            slots.set(i, ItemStack.EMPTY);
        }
    }
}
