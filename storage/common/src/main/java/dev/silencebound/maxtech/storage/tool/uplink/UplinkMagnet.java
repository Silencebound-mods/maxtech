package dev.silencebound.maxtech.storage.tool.uplink;

import dev.silencebound.maxtech.lib.api.carried.CarriedItems;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The pickup magnet's key: the client sends {@link Toggle} when the key is pressed with no screen open, and the server
 * flips the magnet of the first pocket uplink the player carries ({@link CarriedItems}: inventory, then accessory
 * slots) and tells them in the action bar. The packet carries no value, so the client cannot set anything but a toggle;
 * from a spectator or a player carrying no uplink it is ignored (the player is told they carry none). Server thread.
 */
public final class UplinkMagnet {
    /** Client to server: the magnet key was pressed. */
    public record Toggle() implements CustomPacketPayload {
        public static final Type<Toggle> TYPE = new Type<>(MaxtechStorage.id("toggle_uplink_magnet"));
        public static final StreamCodec<ByteBuf, Toggle> STREAM_CODEC = StreamCodec.unit(new Toggle());

        @Override
        public Type<Toggle> type() {
            return TYPE;
        }
    }

    private UplinkMagnet() {
    }

    /** Registers the payload; called once during mod construction. */
    static void register() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Toggle.TYPE, Toggle.STREAM_CODEC,
                (payload, player) -> {
                    if (player instanceof ServerPlayer server) {
                        toggle(server);
                    }
                });
    }

    /**
     * Flips the magnet of the first uplink {@code player} carries; returns the new state, or empty when the player
     * carries no uplink or is a spectator (nothing changes).
     */
    public static Optional<Boolean> toggle(ServerPlayer player) {
        if (player.isSpectator()) {
            return Optional.empty();
        }
        ItemStack uplink = CarriedItems.find(player, PocketUplinkItem.class);
        if (uplink.isEmpty()) {
            PocketUplinkItem.tell(player, Component.translatable(UplinkContent.MAGNET_NONE_KEY));
            return Optional.empty();
        }
        UplinkSettings settings = PocketUplinkItem.settings(uplink);
        UplinkSettings changed = settings.withMagnet(!settings.magnet());
        uplink.set(UplinkContent.SETTINGS.get(), changed);
        PocketUplinkItem.tell(player,
                Component.translatable(changed.magnet() ? UplinkContent.MAGNET_ON_KEY : UplinkContent.MAGNET_OFF_KEY));
        return Optional.of(changed.magnet());
    }
}
