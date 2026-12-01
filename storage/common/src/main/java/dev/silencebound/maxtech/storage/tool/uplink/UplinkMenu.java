package dev.silencebound.maxtech.storage.tool.uplink;

import dev.silencebound.maxtech.lib.api.carried.CarriedSlot;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.tool.universal.UniversalTerminalItem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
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
 * Settings live on the item in the carried slot the menu was opened from (a hand, or any slot the universal terminal
 * was opened from, an accessory slot too); the client cannot read every such slot, so the server sends the settings
 * with the open buffer and again with {@link Sync} whenever they change. Nothing moves in this menu.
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

    /** Server to client: the settings of the uplink behind the open menu {@code containerId} changed. */
    public record Sync(int containerId, UplinkSettings settings) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(MaxtechStorage.id("uplink_settings"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Sync::containerId, UplinkSettings.STREAM_CODEC, Sync::settings, Sync::new);

        @Override
        public Type<Sync> type() {
            return TYPE;
        }
    }

    /** The slot the uplink sits in; {@link CarriedSlot#EMPTY} on the client. */
    private final CarriedSlot slot;
    private final Player owner;
    private final boolean universal;
    /** The client's copy of the settings; on the server what was last sent. */
    private UplinkSettings shown;

    private UplinkMenu(int containerId, Inventory inventory, CarriedSlot slot, boolean universal,
            UplinkSettings shown) {
        super(UplinkContent.MENU.get(), containerId);
        this.slot = slot;
        this.owner = inventory.player;
        this.universal = universal;
        this.shown = shown;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + (row + 1) * 9, INVENTORY_X + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, INVENTORY_X + column * 18, INVENTORY_Y + 58));
        }
    }

    /** Registers the settings payload; called once during mod construction. */
    static void register() {
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Sync.TYPE, Sync.STREAM_CODEC,
                (payload, player) -> {
                    if (player.containerMenu instanceof UplinkMenu menu && menu.containerId == payload.containerId()) {
                        menu.shown = payload.settings();
                    }
                });
    }

    /** The client's menu. */
    public static UplinkMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        boolean universal = buffer.readBoolean();
        return new UplinkMenu(containerId, inventory, CarriedSlot.EMPTY, universal,
                UplinkSettings.STREAM_CODEC.decode(buffer));
    }

    /** The server's menu for the uplink in {@code hand}. */
    public static UplinkMenu server(int containerId, Inventory inventory, InteractionHand hand) {
        return server(containerId, inventory, CarriedSlot.hand(inventory.player, hand));
    }

    /** The server's menu for the uplink in {@code slot}. */
    public static UplinkMenu server(int containerId, Inventory inventory, CarriedSlot slot) {
        ItemStack stack = slot.get();
        return new UplinkMenu(containerId, inventory, slot, UniversalTerminalItem.is(stack),
                PocketUplinkItem.settings(stack));
    }

    /** Opens the GUI of the uplink in {@code hand} of {@code player}. */
    public static void open(ServerPlayer player, InteractionHand hand, Component title) {
        open(player, CarriedSlot.hand(player, hand), title);
    }

    /** Opens the GUI of the uplink (or universal terminal) in {@code slot} of {@code player}. */
    public static void open(ServerPlayer player, CarriedSlot slot, Component title) {
        ItemStack stack = slot.get();
        boolean universal = UniversalTerminalItem.is(stack);
        UplinkSettings settings = PocketUplinkItem.settings(stack);
        Platform.get().menus().open(player, new SimpleMenuProvider((id, inv, opener) -> server(id, inv, slot), title),
                buffer -> {
                    buffer.writeBoolean(universal);
                    UplinkSettings.STREAM_CODEC.encode(buffer, settings);
                });
    }

    /** The uplink being set up; empty once it left its slot (and always on the client). */
    public ItemStack uplink() {
        ItemStack stack = slot.get();
        return stack.getItem() instanceof PocketUplink ? stack : ItemStack.EMPTY;
    }

    /** The slot the uplink was opened from; {@link CarriedSlot#EMPTY} on the client. */
    public CarriedSlot slot() {
        return slot;
    }

    /** Whether the menu was opened from a universal terminal, whose other screens its screen then offers. */
    public boolean universal() {
        return universal;
    }

    /** The uplink's settings: the item's on the server, the last synced ones on the client. */
    public UplinkSettings settings() {
        ItemStack uplink = uplink();
        return uplink.isEmpty() ? shown : PocketUplinkItem.settings(uplink);
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        ItemStack uplink = uplink();
        if (uplink.isEmpty()) {
            return;
        }
        UplinkSettings now = PocketUplinkItem.settings(uplink);
        if (!now.equals(shown)) {
            shown = now;
            // A GameTest player has no connection to send the settings to.
            if (owner instanceof ServerPlayer server && server.connection != null) {
                Platform.get().network().sendToPlayer(server, new Sync(containerId, now));
            }
        }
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
