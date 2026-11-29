package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/**
 * The members of a {@link DisplaySourceKind#TAG_COUNT} screen's tag that the network holds, server to client, at most
 * {@link #MAX} items in a fixed order: the icon cycles through them. Sent by {@link ScreenWorker} only to the players
 * who can see the screen, when the list changed or a player started seeing it, and at most every
 * {@code display.updateTicks}.
 *
 * @param held
 *            the held items, one entry per item
 */
public record DisplayHeldUpdate(BlockPos pos, int side, List<Item> held) implements CustomPacketPayload {
    /** Most items the icon cycles through. */
    public static final int MAX = 16;
    public static final Type<DisplayHeldUpdate> TYPE = new Type<>(MaxtechStorage.id("display_held"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DisplayHeldUpdate> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, DisplayHeldUpdate::pos, ByteBufCodecs.BYTE.map(Byte::intValue, Integer::byteValue),
            DisplayHeldUpdate::side, ByteBufCodecs.registry(Registries.ITEM).apply(ByteBufCodecs.list(MAX)),
            DisplayHeldUpdate::held, DisplayHeldUpdate::new);

    @Override
    public Type<DisplayHeldUpdate> type() {
        return TYPE;
    }

    static void handle(DisplayHeldUpdate update, Player player) {
        DisplayView view = DisplayTargets.view(player.level(), update.pos, update.side);
        if (view != null) {
            view.held(update.held);
        }
    }
}
