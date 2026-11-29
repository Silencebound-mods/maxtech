package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/**
 * The values of a custom display's template slots that changed, server to client ({@link ScreenWorker}): only to the
 * players who can see the screen, only the changed slots, at most every {@code display.updateTicks}. {@code size} is
 * the template's slot count; {@code full} says every slot is in the list (a new viewer, new settings), so the client
 * drops what it had.
 */
public record DisplayTemplateUpdate(BlockPos pos, int side, int size, boolean full,
        List<Entry> entries) implements CustomPacketPayload {
    public static final Type<DisplayTemplateUpdate> TYPE = new Type<>(MaxtechStorage.id("display_template"));

    /** One slot's value and the item it shows, if any. */
    public record Entry(int slot, long value, Optional<Item> item) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Entry::slot, ByteBufCodecs.VAR_LONG, Entry::value,
                ByteBufCodecs.optional(ByteBufCodecs.registry(Registries.ITEM)), Entry::item, Entry::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, DisplayTemplateUpdate> STREAM_CODEC = StreamCodec
            .composite(BlockPos.STREAM_CODEC, DisplayTemplateUpdate::pos,
                    ByteBufCodecs.BYTE.map(Byte::intValue, Integer::byteValue), DisplayTemplateUpdate::side,
                    ByteBufCodecs.VAR_INT, DisplayTemplateUpdate::size, ByteBufCodecs.BOOL, DisplayTemplateUpdate::full,
                    Entry.STREAM_CODEC.apply(ByteBufCodecs.list(DisplayTemplate.MAX_SLOTS)),
                    DisplayTemplateUpdate::entries, DisplayTemplateUpdate::new);

    public DisplayTemplateUpdate {
        size = Math.clamp(size, 0, DisplayTemplate.MAX_SLOTS);
        entries = List.copyOf(entries);
    }

    @Override
    public Type<DisplayTemplateUpdate> type() {
        return TYPE;
    }

    static void handle(DisplayTemplateUpdate update, Player player) {
        DisplayView view = DisplayTargets.view(player.level(), update.pos, update.side);
        if (view != null) {
            view.template(update);
        }
    }
}
