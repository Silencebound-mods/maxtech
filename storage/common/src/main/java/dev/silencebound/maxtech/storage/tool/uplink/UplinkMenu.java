package dev.silencebound.maxtech.storage.tool.uplink;

import dev.silencebound.maxtech.lib.platform.Platform;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The pocket uplink's GUI: the player's inventory below three switches (overflow, magnet, allow or deny list) and
 * {@link UplinkSettings#SLOTS} list slots. The list slots are drawn by the screen, not real slots: a click sends a menu
 * button, and the server puts the item on the cursor into that list slot, or empties the slot when the cursor is empty.
 * Settings live on the uplink in the opening hand, so vanilla's slot sync shows every change on the client without a
 * payload of our own. Nothing moves in this menu.
 */
public final class UplinkMenu extends AbstractContainerMenu {
    public static final int WIDTH = 176;
    public static final int HEIGHT = 156;
    public static final int INVENTORY_X = 8;
    public static final int INVENTORY_Y = 74;
    /** Where the list slots start, and the switches' row. */
    public static final int LIST_X = 8;
    public static final int LIST_Y = 44;
    public static final int SWITCH_Y = 20;

    /** Menu button ids: {@code 0 .. SLOTS - 1} act on that list slot; the rest are below. */
    public static final int BUTTON_MAGNET = UplinkSettings.SLOTS;
    public static final int BUTTON_OVERFLOW = UplinkSettings.SLOTS + 1;
    public static final int BUTTON_MODE = UplinkSettings.SLOTS + 2;

    private final Inventory inventory;
    private final InteractionHand hand;

    private UplinkMenu(int containerId, Inventory inventory, InteractionHand hand) {
        super(UplinkContent.MENU.get(), containerId);
        this.inventory = inventory;
        this.hand = hand;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + (row + 1) * 9, INVENTORY_X + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, INVENTORY_X + column * 18, INVENTORY_Y + 58));
        }
    }

    /** The client's menu. */
    public static UplinkMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        return new UplinkMenu(containerId, inventory,
                buffer.readBoolean() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
    }

    /** The server's menu for the uplink in {@code hand}. */
    public static UplinkMenu server(int containerId, Inventory inventory, InteractionHand hand) {
        return new UplinkMenu(containerId, inventory, hand);
    }

    /** Opens the GUI of the uplink in {@code hand} of {@code player}. */
    public static void open(ServerPlayer player, InteractionHand hand, Component title) {
        Platform.get().menus().open(player, new SimpleMenuProvider((id, inv, opener) -> server(id, inv, hand), title),
                buffer -> buffer.writeBoolean(hand == InteractionHand.OFF_HAND));
    }

    /** The uplink being set up; empty once it left the hand. */
    public ItemStack uplink() {
        ItemStack stack = inventory.player.getItemInHand(hand);
        return stack.getItem() instanceof PocketUplinkItem ? stack : ItemStack.EMPTY;
    }

    /** The uplink's settings, as the slot sync last brought them on the client. */
    public UplinkSettings settings() {
        return PocketUplinkItem.settings(uplink());
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        ItemStack uplink = uplink();
        if (id < 0 || id > BUTTON_MODE || uplink.isEmpty()) {
            return false;
        }
        UplinkSettings settings = PocketUplinkItem.settings(uplink);
        UplinkSettings changed;
        if (id < UplinkSettings.SLOTS) {
            ItemStack carried = getCarried();
            changed = carried.isEmpty()
                    ? settings.withoutSlot(id)
                    : settings.withSlot(id, carried.getItem(), PocketUplinkItem.filterSize());
        } else if (id == BUTTON_MAGNET) {
            changed = settings.withMagnet(!settings.magnet());
        } else if (id == BUTTON_OVERFLOW) {
            changed = settings.withActive(!settings.active());
        } else {
            changed = settings.withDeny(!settings.deny());
        }
        uplink.set(UplinkContent.SETTINGS.get(), changed);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return !uplink().isEmpty();
    }
}
