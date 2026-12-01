package dev.silencebound.maxtech.lib.api.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.ApiStatus;

/**
 * Play-phase custom payloads through Lib, so common code never touches the loader's networking: register each payload
 * type during mod construction, then send it. Lib registers a mod's payloads in that mod's own registration event, with
 * the mod's version as the channel version: a client and a server with different versions of the mod refuse to connect
 * instead of misreading packets. A mod must declare its {@code maxtech_lib} dependency with {@code ordering = "AFTER"}.
 * <p>
 * Handlers run on the main thread of the receiving side (the server thread, or the client's render thread). Sending
 * from the server is safe from the server thread; {@link #sendToServer} only on the client.
 */
@ApiStatus.Experimental
public final class Payloads {
    private static volatile Backend backend = new Unset();

    private Payloads() {
    }

    /**
     * Registers a payload the server sends to clients. Call during {@code modId}'s construction, before its payload
     * registration event.
     *
     * @throws IllegalStateException
     *             before Lib has initialised, after the registration event, or when {@code modId} is not a loaded mod
     */
    public static <T extends CustomPacketPayload> void registerToClient(String modId, CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Handler<T> handler) {
        backend.registerToClient(modId, type, codec, handler);
    }

    /**
     * Registers a payload clients send to the server. Treat what arrives as untrusted: check that the player may do
     * what it asks. Call during {@code modId}'s construction, as {@link #registerToClient}.
     *
     * @throws IllegalStateException
     *             before Lib has initialised, after the registration event, or when {@code modId} is not a loaded mod
     */
    public static <T extends CustomPacketPayload> void registerToServer(String modId, CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Handler<T> handler) {
        backend.registerToServer(modId, type, codec, handler);
    }

    /** Sends {@code payload} to {@code player}'s client. Server thread. */
    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        backend.sendToPlayer(player, payload);
    }

    /** Sends {@code payload} to the server. Client only. */
    public static void sendToServer(CustomPacketPayload payload) {
        backend.sendToServer(payload);
    }

    /**
     * Sends {@code payload} to every player whose client has the chunk at {@code chunk} loaded in {@code level}; for
     * updates about something in that chunk. Server thread.
     */
    public static void sendToTrackingChunk(ServerLevel level, ChunkPos chunk, CustomPacketPayload payload) {
        backend.sendToTrackingChunk(level, chunk, payload);
    }

    /** Sets where the calls here go; Lib calls it once during init. Unit tests may set a fake. */
    @ApiStatus.Internal
    public static void setBackend(Backend source) {
        backend = source;
    }

    /**
     * Handles a received payload.
     *
     * @param <T>
     *            the payload type
     */
    @FunctionalInterface
    public interface Handler<T> {
        /**
         * Handles {@code payload} on the receiving side's main thread. {@code player} is the sender on the server and
         * the local player on the client.
         */
        void handle(T payload, Player player);
    }

    /** Lib's side of {@link Payloads}. */
    @ApiStatus.Internal
    public interface Backend {
        /** See {@link Payloads#registerToClient}. */
        <T extends CustomPacketPayload> void registerToClient(String modId, CustomPacketPayload.Type<T> type,
                StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Handler<T> handler);

        /** See {@link Payloads#registerToServer}. */
        <T extends CustomPacketPayload> void registerToServer(String modId, CustomPacketPayload.Type<T> type,
                StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Handler<T> handler);

        /** See {@link Payloads#sendToPlayer}. */
        void sendToPlayer(ServerPlayer player, CustomPacketPayload payload);

        /** See {@link Payloads#sendToServer}. */
        void sendToServer(CustomPacketPayload payload);

        /** See {@link Payloads#sendToTrackingChunk}. */
        void sendToTrackingChunk(ServerLevel level, ChunkPos chunk, CustomPacketPayload payload);
    }

    private static final class Unset implements Backend {
        private static IllegalStateException early() {
            return new IllegalStateException("MaxTech Lib has not set up payloads yet");
        }

        @Override
        public <T extends CustomPacketPayload> void registerToClient(String modId, CustomPacketPayload.Type<T> type,
                StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Handler<T> handler) {
            throw early();
        }

        @Override
        public <T extends CustomPacketPayload> void registerToServer(String modId, CustomPacketPayload.Type<T> type,
                StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Handler<T> handler) {
            throw early();
        }

        @Override
        public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
            throw early();
        }

        @Override
        public void sendToServer(CustomPacketPayload payload) {
            throw early();
        }

        @Override
        public void sendToTrackingChunk(ServerLevel level, ChunkPos chunk, CustomPacketPayload payload) {
            throw early();
        }
    }
}
