package dev.silencebound.maxtech.storage.crafting.library;

import dev.silencebound.maxtech.lib.platform.Platform;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A library shelf's slots over the player's inventory (recipe book PR 3; the book's own screen comes with the terminal
 * tab). The slots take recipe memory, one each. Taking memory out, by any click, asks the shelf first
 * ({@link LibraryShelfBlockEntity#takeRefusal}) and is refused with a message when the library's book would be over its
 * capacity; the client's slots never refuse, and the server's answer puts the slot back.
 */
public final class LibraryShelfMenu extends AbstractContainerMenu {
    public static final int WIDTH = 176;
    public static final int HEIGHT = 140;
    public static final int SLOTS_X = 53;
    public static final int SLOTS_Y = 22;
    public static final int SLOT_STEP = 18;
    public static final int INVENTORY_X = 8;
    public static final int INVENTORY_Y = 58;

    private final @Nullable LibraryShelfBlockEntity shelf;
    private final Container container;

    private LibraryShelfMenu(int containerId, Inventory inventory, @Nullable LibraryShelfBlockEntity shelf,
            Container container) {
        super(LibraryContent.SHELF_MENU.get(), containerId);
        this.shelf = shelf;
        this.container = container;
        for (int i = 0; i < LibraryShelfBlockEntity.SLOTS; i++) {
            addSlot(new MemorySlot(container, i, SLOTS_X + i * SLOT_STEP, SLOTS_Y));
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + (row + 1) * 9, INVENTORY_X + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, INVENTORY_X + column * 18, INVENTORY_Y + 58));
        }
    }

    /** The client's menu; slot sync fills the memory. */
    public static LibraryShelfMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        return new LibraryShelfMenu(containerId, inventory, null, new SimpleContainer(LibraryShelfBlockEntity.SLOTS));
    }

    /** The server's menu over {@code shelf}'s slots. */
    public static LibraryShelfMenu forShelf(int containerId, Inventory inventory, LibraryShelfBlockEntity shelf) {
        return new LibraryShelfMenu(containerId, inventory, shelf, shelf.slots());
    }

    /** Opens {@code shelf}'s slots for {@code player}. */
    public static void open(ServerPlayer player, LibraryShelfBlockEntity shelf, Component title) {
        Platform.get().menus().open(player,
                new SimpleMenuProvider((id, inventory, opener) -> forShelf(id, inventory, shelf), title),
                buffer -> buffer.writeBlockPos(shelf.getBlockPos()));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int memory = LibraryShelfBlockEntity.SLOTS;
        if (index < memory) {
            if (!moveItemStackTo(stack, memory, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (RecipeMemoryItem.tierOf(stack) == 0 || !moveItemStackTo(stack, 0, memory, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return shelf == null || container.stillValid(player);
    }

    /** A memory slot: recipe memory only, one per slot, and taking out asks the shelf. */
    private final class MemorySlot extends Slot {
        MemorySlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return RecipeMemoryItem.tierOf(stack) > 0;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public boolean mayPickup(Player player) {
            LibraryShelfBlockEntity current = shelf;
            if (current == null) {
                return true;
            }
            if (current.isRemoved()) {
                return false;
            }
            Component refusal = current.takeRefusal(getContainerSlot());
            if (refusal != null) {
                player.displayClientMessage(refusal, true);
                return false;
            }
            return true;
        }
    }
}
