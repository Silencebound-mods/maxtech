package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.TemplateTexts;
import dev.silencebound.maxtech.storage.display.template.Templates;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Client to server: the template a player saved in a display's text editor, for the screen behind the open display menu
 * {@code containerId}; saving turns the display into a custom one. Checked like {@link DisplayTextSave}: the player's
 * open, valid display menu, the menu's access check, one save per player per tick, and the template must parse without
 * a problem under the server's limits ({@link Templates#parse}: length, lines, placeholders, known items). A refused
 * save changes nothing, and the editor learns why from a {@link DisplayTemplateReply}. Going back to the preset is a
 * menu button ({@link DisplayMenu#BACK_TO_PRESET}).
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
        save(player, save.containerId, save.text);
    }

    /**
     * Applies a save from {@code player} as the payload handler does and answers the player's editor with a
     * {@link DisplayTemplateReply} (none without the menu); server thread.
     */
    public static DisplayTextSave.Result save(Player player, int containerId, String text) {
        DisplayTextSave.Result result = apply(player, containerId, text);
        if (result != DisplayTextSave.Result.NO_MENU && player instanceof ServerPlayer serverPlayer) {
            DisplaySync.send(serverPlayer, reply(containerId, result, text));
        }
        return result;
    }

    /** The answer to a save of {@code text} that ended as {@code result}. */
    static DisplayTemplateReply reply(int containerId, DisplayTextSave.Result result, String text) {
        Component reason = switch (result) {
            case SAVED, NO_MENU -> Component.empty();
            case NO_ACCESS -> Component.translatable(TemplateTexts.REFUSED_ACCESS);
            case TOO_SOON -> Component.translatable(TemplateTexts.REFUSED_TOO_SOON);
            case INVALID -> {
                DisplayTemplate parsed = Templates.parse(text);
                yield parsed.ok()
                        ? Component.translatable(TemplateTexts.REFUSED)
                        : Component.translatable(TemplateTexts.REFUSED_PROBLEM,
                                TemplateTexts.problem(parsed.problems().getFirst()));
            }
        };
        return new DisplayTemplateReply(containerId, result == DisplayTextSave.Result.SAVED, reason);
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
