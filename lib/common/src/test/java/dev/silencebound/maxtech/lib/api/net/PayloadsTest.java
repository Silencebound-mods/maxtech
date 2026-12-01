package dev.silencebound.maxtech.lib.api.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.platform.NetworkHelper;
import dev.silencebound.maxtech.lib.platform.PlatformPayloads;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PayloadsTest {
    private record Ping(int value) implements CustomPacketPayload {
        static final Type<Ping> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("test", "ping"));
        static final StreamCodec<RegistryFriendlyByteBuf, Ping> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT,
                Ping::value, Ping::new);

        @Override
        public Type<Ping> type() {
            return TYPE;
        }
    }

    /** What Lib's loader side saw: one entry per registration, with the handler Lib gave it. */
    private record Registered(String modId, boolean toClient, CustomPacketPayload.Type<?> type, Object codec,
            NetworkHelper.PayloadHandler<?> handler) {
    }

    private static final class RecordingNetwork implements NetworkHelper {
        final List<Registered> registered = new ArrayList<>();
        final List<CustomPacketPayload> toServer = new ArrayList<>();
        final List<CustomPacketPayload> toPlayer = new ArrayList<>();
        final List<CustomPacketPayload> toChunk = new ArrayList<>();
        @Nullable
        ChunkPos lastChunk;

        @Override
        public <T extends CustomPacketPayload> void registerToClient(String modId, CustomPacketPayload.Type<T> type,
                StreamCodec<? super RegistryFriendlyByteBuf, T> codec, PayloadHandler<T> handler) {
            registered.add(new Registered(modId, true, type, codec, handler));
        }

        @Override
        public <T extends CustomPacketPayload> void registerToServer(String modId, CustomPacketPayload.Type<T> type,
                StreamCodec<? super RegistryFriendlyByteBuf, T> codec, PayloadHandler<T> handler) {
            registered.add(new Registered(modId, false, type, codec, handler));
        }

        @Override
        public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
            toPlayer.add(payload);
        }

        @Override
        public void sendToServer(CustomPacketPayload payload) {
            toServer.add(payload);
        }

        @Override
        public void sendToTrackingChunk(ServerLevel level, ChunkPos chunkPos, CustomPacketPayload payload) {
            lastChunk = chunkPos;
            toChunk.add(payload);
        }
    }

    private final RecordingNetwork network = new RecordingNetwork();

    private Object unset;

    private static Field backendField() throws ReflectiveOperationException {
        Field field = Payloads.class.getDeclaredField("backend");
        field.setAccessible(true);
        return field;
    }

    @BeforeEach
    void install() throws ReflectiveOperationException {
        unset = backendField().get(null);
        Payloads.setBackend(new PlatformPayloads(network));
    }

    /** Puts back the backend Payloads started with, so no other test sees ours. */
    @AfterEach
    void uninstall() throws ReflectiveOperationException {
        backendField().set(null, unset);
    }

    @SuppressWarnings("unchecked")
    private static void deliver(Registered registration, Ping payload) {
        ((NetworkHelper.PayloadHandler<Ping>) registration.handler()).handle(payload, noPlayer());
    }

    @SuppressWarnings("NullAway") // The handlers here ignore the player; a real one never gets null.
    private static Player noPlayer() {
        return null;
    }

    @SuppressWarnings("NullAway") // The recording network ignores the player and level.
    private static ServerPlayer noServerPlayer() {
        return null;
    }

    @SuppressWarnings("NullAway")
    private static ServerLevel noLevel() {
        return null;
    }

    @Test
    void registrationsReachTheLoaderWithTypeCodecAndDirection() {
        List<Ping> received = new ArrayList<>();
        Payloads.registerToClient("test", Ping.TYPE, Ping.CODEC, (payload, player) -> received.add(payload));
        Payloads.registerToServer("other", Ping.TYPE, Ping.CODEC, (payload, player) -> received.add(payload));

        assertEquals(2, network.registered.size());
        Registered toClient = network.registered.get(0);
        assertEquals("test", toClient.modId());
        assertTrue(toClient.toClient());
        assertSame(Ping.TYPE, toClient.type());
        assertSame(Ping.CODEC, toClient.codec());
        Registered toServer = network.registered.get(1);
        assertEquals("other", toServer.modId());
        assertFalse(toServer.toClient());

        deliver(toClient, new Ping(3));
        deliver(toServer, new Ping(4));
        assertEquals(List.of(new Ping(3), new Ping(4)), received);
    }

    @Test
    void sendsGoToTheLoader() {
        Ping ping = new Ping(1);
        Payloads.sendToServer(ping);
        assertEquals(List.of(ping), network.toServer);
    }

    @Test
    void sendToPlayerGoesToTheLoader() {
        Ping ping = new Ping(2);
        Payloads.sendToPlayer(noServerPlayer(), ping);
        assertEquals(List.of(ping), network.toPlayer);
    }

    @Test
    void sendToTrackingChunkGoesToTheLoader() {
        Ping ping = new Ping(5);
        ChunkPos chunk = new ChunkPos(3, -4);
        Payloads.sendToTrackingChunk(noLevel(), chunk, ping);
        assertEquals(List.of(ping), network.toChunk);
        assertEquals(chunk, network.lastChunk);
    }

    @Test
    void anUnsetBackendThrows() throws ReflectiveOperationException {
        backendField().set(null, unset);
        assertThrows(IllegalStateException.class, () -> Payloads.sendToServer(new Ping(1)));
        assertThrows(IllegalStateException.class,
                () -> Payloads.registerToServer("test", Ping.TYPE, Ping.CODEC, (payload, player) -> {
                }));
    }
}
