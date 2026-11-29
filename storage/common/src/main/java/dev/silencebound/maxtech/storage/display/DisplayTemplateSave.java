package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.Templates;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.UUID;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * Client to server: the template a player saved in a display's text editor, for the screen behind the open display menu
 * {@code containerId}; saving turns the display into a custom one. Checked like {@link DisplayTextSave}: the player's
 * open, valid display menu, the menu's access check, one save per player per tick, and the template must parse without
 * a problem under the server's limits ({@link Templates#parse}: length, lines, placeholders, known items). A refused
 * save changes nothing. Going back to the preset is a menu button ({@link DisplayMenu#BACK_TO_PRESET}).
 */
public record DisplayTemplateSave(int containerId, String text) implements CustomPacketPayload {
    public static final Type<DisplayTemplateSave> TYPE = new Type<>(MaxtechStorage.id("display_template_save"));
    public static final StreamCodec<ByteBuf, DisplayTemplateSave> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DisplayTemplateSave::containerId,
            ByteBufCodecs.stringUtf8(DisplayTemplate.MAX_LENGTH), DisplayTemplateSave::text, DisplayTemplateSave::new);

    /** The game tick of each player's last save. */
    private static final Object2LongOpenHashMap<UUID> LAST_SAVE = new Object2LongOpenHashMap<>();

    static {
        LAST_SAVE.defaultReturnValue(Long.MIN_VALUE);
    }

    @Override
    public Type<DisplayTemplateSave> type() {
        return TYPE;
    }

    /** Forgets the save ticks; when the server stops. */
    static void clear() {
        LAST_SAVE.clear();
    }

    static void handle(DisplayTemplateSave save, Player player) {
        apply(player, save.containerId, save.text);
    }

    /** Applies a save from {@code player}, as the payload handler does; server thread. */
    public static DisplayTextSave.Result apply(Player player, int containerId, String text) {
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
        if (text.length() > DisplayTemplate.MAX_LENGTH || !Templates.parse(text).ok()) {
            return DisplayTextSave.Result.INVALID;
        }
        device.applySettings(device.settings().withTemplate(text));
        return DisplayTextSave.Result.SAVED;
    }
}
