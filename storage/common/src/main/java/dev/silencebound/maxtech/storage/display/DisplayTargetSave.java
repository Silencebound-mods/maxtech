package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.UUID;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * Client to server: the target amount a player typed for the styled faces ({@link StyleSettings#target()}), for the
 * screen behind the open display menu {@code containerId}. Checked like {@link DisplayTextSave}: the player's open,
 * valid display menu, the menu's access check, one save per player per tick, and an amount that parses
 * ({@link DisplayStyles#parseAmount}; blank clears it). A refused save changes nothing.
 */
public record DisplayTargetSave(int containerId, String value) implements CustomPacketPayload {
    /** Longest text the packet carries. */
    public static final int MAX_LENGTH = 24;
    public static final Type<DisplayTargetSave> TYPE = new Type<>(MaxtechStorage.id("display_target_save"));
    public static final StreamCodec<ByteBuf, DisplayTargetSave> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DisplayTargetSave::containerId, ByteBufCodecs.stringUtf8(MAX_LENGTH),
            DisplayTargetSave::value, DisplayTargetSave::new);

    /** The game tick of each player's last save. */
    private static final Object2LongOpenHashMap<UUID> LAST_SAVE = new Object2LongOpenHashMap<>();

    static {
        LAST_SAVE.defaultReturnValue(Long.MIN_VALUE);
    }

    @Override
    public Type<DisplayTargetSave> type() {
        return TYPE;
    }

    /** Forgets the save ticks; when the server stops. */
    static void clear() {
        LAST_SAVE.clear();
    }

    static void handle(DisplayTargetSave save, Player player) {
        apply(player, save.containerId, save.value);
    }

    /** Applies a save from {@code player}, as the payload handler does; server thread. */
    public static DisplayTextSave.Result apply(Player player, int containerId, String value) {
        if (!(player.containerMenu instanceof DisplayMenu menu) || menu.containerId != containerId) {
            return DisplayTextSave.Result.NO_MENU;
        }
        DisplayDevice device = menu.device();
        if (device == null) {
            return DisplayTextSave.Result.NO_MENU;
        }
        if (player.isSpectator() || !menu.stillValid(player)) {
            return DisplayTextSave.Result.NO_ACCESS;
        }
        long tick = player.level().getGameTime();
        if (LAST_SAVE.put(player.getUUID(), tick) == tick) {
            return DisplayTextSave.Result.TOO_SOON;
        }
        long target = DisplayStyles.parseAmount(value);
        if (target < 0) {
            return DisplayTextSave.Result.INVALID;
        }
        DisplaySettings settings = device.settings();
        device.applySettings(settings.withStyle(settings.style().withTarget(target)));
        return DisplayTextSave.Result.SAVED;
    }
}
