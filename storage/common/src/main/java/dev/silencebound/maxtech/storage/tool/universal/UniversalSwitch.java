package dev.silencebound.maxtech.storage.tool.universal;

import dev.silencebound.maxtech.lib.api.carried.CarriedSlot;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalSource;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletMenu;
import dev.silencebound.maxtech.storage.tool.tablet.TabletAccess;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkMenu;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jspecify.annotations.Nullable;

/**
 * Switching the universal terminal's screen: the client sends {@link Switch} with the open menu's container id and the
 * wanted {@link UniversalMode}, and the server opens that mode's screen for the same carried slot, with the same reach,
 * power and access checks as using the item. The server trusts nothing in the packet: the id must be the player's open
 * menu, that menu must have been opened from a universal terminal still in its slot, and the mode must exist and differ
 * from the open one; anything else is ignored. Server thread.
 */
public final class UniversalSwitch {
    /** Why a switch did or did not happen; for tests. */
    public enum Outcome {
        SWITCHED, BAD_MODE, NOT_OPEN, NOT_UNIVERSAL, SAME_MODE
    }

    /** Client to server: show {@code mode} ({@link UniversalMode} index) instead of the menu {@code containerId}. */
    public record Switch(int containerId, int mode) implements CustomPacketPayload {
        public static final Type<Switch> TYPE = new Type<>(MaxtechStorage.id("switch_universal_mode"));
        public static final StreamCodec<ByteBuf, Switch> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT,
                Switch::containerId, ByteBufCodecs.VAR_INT, Switch::mode, Switch::new);

        @Override
        public Type<Switch> type() {
            return TYPE;
        }
    }

    /** Opens a mode's screen for a carried slot; {@link UniversalTerminalItem#open} in play. */
    @FunctionalInterface
    public interface Opener {
        void open(ServerPlayer player, CarriedSlot slot, UniversalMode mode);
    }

    private UniversalSwitch() {
    }

    /** Registers the payload; called once during mod construction. */
    static void register() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Switch.TYPE, Switch.STREAM_CODEC,
                (payload, player) -> {
                    if (player instanceof ServerPlayer server) {
                        handle(server, payload.containerId(), payload.mode());
                    }
                });
    }

    /** Asks the server to show {@code mode} instead of the open menu {@code containerId}. Client side. */
    public static void request(int containerId, UniversalMode mode) {
        Platform.get().network().sendToServer(new Switch(containerId, mode.index()));
    }

    /** Applies one switch request from {@code player}; see the class comment for what is refused. */
    public static Outcome handle(ServerPlayer player, int containerId, int modeIndex) {
        return handle(player, containerId, modeIndex, UniversalTerminalItem::open);
    }

    /**
     * As {@link #handle(ServerPlayer, int, int)}, opening through {@code opener}: tests build the server menus
     * themselves, since a GameTest player cannot receive the open-screen packet.
     */
    @SuppressWarnings("ReferenceEquality") // menus are compared by identity
    public static Outcome handle(ServerPlayer player, int containerId, int modeIndex, Opener opener) {
        UniversalMode mode = UniversalMode.byIndex(modeIndex);
        if (mode == null) {
            return Outcome.BAD_MODE;
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (player.isSpectator() || menu == player.inventoryMenu || menu.containerId != containerId
                || !menu.stillValid(player)) {
            return Outcome.NOT_OPEN;
        }
        CarriedSlot slot = slotOf(menu);
        if (slot == null || !UniversalTerminalItem.is(slot.get())) {
            return Outcome.NOT_UNIVERSAL;
        }
        if (mode == modeOf(menu)) {
            return Outcome.SAME_MODE;
        }
        opener.open(player, slot, mode);
        return Outcome.SWITCHED;
    }

    /** The carried slot {@code menu} was opened from, or null for a menu of another kind. */
    static @Nullable CarriedSlot slotOf(AbstractContainerMenu menu) {
        if (menu instanceof TerminalMenu terminal && terminal.source() instanceof WirelessTerminalSource source) {
            return source.slot();
        }
        if (menu instanceof CraftingTabletMenu tablet) {
            TabletAccess access = tablet.access();
            return access == null ? null : access.slot();
        }
        if (menu instanceof UplinkMenu uplink) {
            return uplink.slot();
        }
        return null;
    }

    /** The mode {@code menu} shows; only called for the menus {@link #slotOf} knows. */
    static UniversalMode modeOf(AbstractContainerMenu menu) {
        if (menu instanceof CraftingTabletMenu) {
            return UniversalMode.CRAFTING;
        }
        return menu instanceof UplinkMenu ? UniversalMode.UPLINK : UniversalMode.TERMINAL;
    }
}
