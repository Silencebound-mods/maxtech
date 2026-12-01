package dev.silencebound.maxtech.lib.platform;

import dev.silencebound.maxtech.lib.api.net.Payloads;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/** The api's {@link Payloads} over {@link Platform#network()}; installed in {@code MaxtechLib.init}. */
public final class PlatformPayloads implements Payloads.Backend {
    private final NetworkHelper network;

    public PlatformPayloads(NetworkHelper network) {
        this.network = network;
    }

    @Override
    public <T extends CustomPacketPayload> void registerToClient(String modId, CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Payloads.Handler<T> handler) {
        network.registerToClient(modId, type, codec, handler::handle);
    }

    @Override
    public <T extends CustomPacketPayload> void registerToServer(String modId, CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Payloads.Handler<T> handler) {
        network.registerToServer(modId, type, codec, handler::handle);
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        network.sendToPlayer(player, payload);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        network.sendToServer(payload);
    }

    @Override
    public void sendToTrackingChunk(ServerLevel level, ChunkPos chunk, CustomPacketPayload payload) {
        network.sendToTrackingChunk(level, chunk, payload);
    }
}
