package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.top.TopItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * The items a {@link DisplaySourceKind#TOP_ITEMS} screen lists, server to client: at most {@link TopItems#MAX} entries
 * of an item, a count and a rate, sent by {@link ScreenWorker} only to the players who can see the screen, when the
 * list changed or a player started seeing it, and at most every {@code display.updateTicks}.
 */
public record DisplayTopUpdate(BlockPos pos, int side, TopItems top) implements CustomPacketPayload {
    public static final Type<DisplayTopUpdate> TYPE = new Type<>(MaxtechStorage.id("display_top"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DisplayTopUpdate> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, DisplayTopUpdate::pos, ByteBufCodecs.BYTE.map(Byte::intValue, Integer::byteValue),
            DisplayTopUpdate::side, TopItems.STREAM_CODEC, DisplayTopUpdate::top, DisplayTopUpdate::new);

    @Override
    public Type<DisplayTopUpdate> type() {
        return TYPE;
    }

    static void handle(DisplayTopUpdate update, Player player) {
        DisplayView view = DisplayTargets.view(player.level(), update.pos, update.side);
        if (view != null) {
            view.top(update.top);
        }
    }
}
