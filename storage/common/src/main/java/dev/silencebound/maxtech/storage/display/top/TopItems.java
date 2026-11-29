package dev.silencebound.maxtech.storage.display.top;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;

/**
 * The items a network stores most of, largest first, for the icon grid and the table
 * ({@link dev.silencebound.maxtech.storage.display.DisplayMode#GRID}). Numbers only, so the client formats them in its
 * own language and the server compares two lists with {@code equals} to send only changes. Immutable.
 *
 * @param entries
 *            at most {@link #MAX} entries
 */
public record TopItems(List<Entry> entries) {
    /** Most items one list holds; a wall shows as many as fit. */
    public static final int MAX = 16;
    public static final TopItems EMPTY = new TopItems(List.of());
    public static final StreamCodec<RegistryFriendlyByteBuf, TopItems> STREAM_CODEC = Entry.STREAM_CODEC
            .apply(ByteBufCodecs.list(MAX)).map(TopItems::new, TopItems::entries);

    /**
     * One item.
     *
     * @param count
     *            how many are stored
     * @param perMinute
     *            how many more came in than went out per minute (negative when it is draining), 0 when not measured
     */
    public record Entry(Item item, long count, long perMinute) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.registry(Registries.ITEM), Entry::item, ByteBufCodecs.VAR_LONG, Entry::count,
                ByteBufCodecs.VAR_LONG, Entry::perMinute, Entry::new);
    }

    public TopItems {
        entries = entries.size() > MAX ? List.copyOf(entries.subList(0, MAX)) : List.copyOf(entries);
    }
}
