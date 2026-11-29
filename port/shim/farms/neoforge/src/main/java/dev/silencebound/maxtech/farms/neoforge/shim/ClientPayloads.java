package dev.silencebound.maxtech.farms.neoforge.shim;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Port only: 26.1 registers a client-bound payload's handler on the client ({@code RegisterClientPayloadHandlersEvent});
 * NeoForge 21.1 takes the handler with the payload in {@code playToClient}. The common registration names
 * {@link #handle}, and the client sets the real handler here at setup, so the server side never loads client classes.
 * A payload with no handler set is dropped. Handlers run on the main thread, NeoForge 21.1's default, as on 26.1.
 */
public final class ClientPayloads {
    private static final Map<CustomPacketPayload.Type<?>, Consumer<CustomPacketPayload>> HANDLERS =
            new ConcurrentHashMap<>();

    private ClientPayloads() {
    }

    /** Sets the client's handler for {@code type}. Client only. */
    @SuppressWarnings("unchecked")
    public static <T extends CustomPacketPayload> void register(CustomPacketPayload.Type<T> type, Consumer<T> handler) {
        HANDLERS.put(type, payload -> handler.accept((T) payload));
    }

    /** The handler NeoForge calls for a received payload. */
    public static void handle(CustomPacketPayload payload, IPayloadContext context) {
        Consumer<CustomPacketPayload> handler = HANDLERS.get(payload.type());
        if (handler != null) {
            handler.accept(payload);
        }
    }
}
