package dev.silencebound.maxtech.storage.terminal;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.Nullable;

/**
 * The answer to a terminal's locate request ({@link ItemLocator}): where the network holds an entry, for the terminal's
 * result panel. The server sends it to the player who asked, naming the terminal menu's container id; the client keeps
 * the last one and its open terminal screen takes it.
 */
public final class LocatePayloads {
    /** The last answer the client got and its screen has not taken yet; client side only. */
    private static volatile @Nullable Result received;

    private LocatePayloads() {
    }

    /** One place holding the entry: the block, the drive slot (-1 for none), the amount and the block's name. */
    public record Row(BlockPos pos, int slot, long amount, Component name) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Row> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Row::pos, ByteBufCodecs.INT, Row::slot, ByteBufCodecs.VAR_LONG, Row::amount,
                ComponentSerialization.STREAM_CODEC, Row::name, Row::new);
    }

    /**
     * Server to client: {@code places} places hold {@code total} of the entry {@code keyName}; {@code rows} lists the
     * largest ones and {@code outlines} the blocks the world highlight shows (more than the rows).
     */
    public record Result(int containerId, Component keyName, long total, int places, List<Row> rows,
            List<BlockPos> outlines) implements CustomPacketPayload {
        public static final Type<Result> TYPE = new Type<>(MaxtechStorage.id("locate_result"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Result> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Result::containerId, ComponentSerialization.STREAM_CODEC, Result::keyName,
                ByteBufCodecs.VAR_LONG, Result::total, ByteBufCodecs.VAR_INT, Result::places,
                Row.CODEC.apply(ByteBufCodecs.list(ItemLocator.MAX_ROWS)), Result::rows,
                BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(ItemLocator.MAX_OUTLINES)), Result::outlines,
                Result::new);

        public Result {
            rows = List.copyOf(rows);
            outlines = List.copyOf(outlines);
        }

        @Override
        public Type<Result> type() {
            return TYPE;
        }
    }

    /** Registers the payload; called once during mod construction. */
    static void init() {
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Result.TYPE, Result.CODEC,
                (payload, player) -> received = payload);
    }

    /** Takes the answer the client got for menu {@code containerId}; null when none came, and taken only once. */
    public static @Nullable Result take(int containerId) {
        Result last = received;
        if (last == null) {
            return null;
        }
        if (last.containerId() != containerId) {
            return null;
        }
        received = null;
        return last;
    }
}
