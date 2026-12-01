package dev.silencebound.maxtech.storage.tool.wheel;

import dev.silencebound.maxtech.lib.api.carried.CarriedItems;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplink;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkReach;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkSupply;
import dev.silencebound.maxtech.storage.tool.wheel.client.WheelScreen;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The quick-request wheel's server side. The wheel belongs to the first pocket uplink (or universal terminal) a player
 * carries ({@link CarriedItems}) and to the network it is bound to: each player has their own pins per network
 * ({@link WheelData}). A pull takes from that network exactly as the uplink supplies builders ({@link UplinkSupply}:
 * the {@link UplinkReach} rules with full access, one transaction counting only what moved, the bridge's surcharge
 * across dimensions); what moved goes to the inventory, and only what the inventory has room for is asked for. Pinning
 * needs only the bound uplink, not reach. Client requests carry a slot and a mode, never a count. Server thread.
 */
public final class RequestWheel {
    /** How much one click pulls. */
    public enum Mode {
        /** One full stack of the item. */
        STACK(0),
        /** A single item. */
        ONE(1),
        /** As many as the inventory has room for. */
        FILL(2);

        private final int index;

        Mode(int index) {
            this.index = index;
        }

        /** The number this mode travels as. */
        public int index() {
            return index;
        }

        /** The mode with {@code index}, STACK for an unknown one. */
        public static Mode byIndex(int index) {
            for (Mode mode : values()) {
                if (mode.index == index) {
                    return mode;
                }
            }
            return STACK;
        }
    }

    /** What a pull did. */
    public enum Outcome {
        /** The player carries no pocket uplink, or is a spectator. */
        NO_UPLINK,
        /** The uplink is not bound to a network. */
        NO_NETWORK,
        /** The network is out of reach or the player lacks full access to it. */
        NO_ACCESS,
        /** The slot holds no pin. */
        NOT_PINNED,
        /** The inventory has no room for the item. */
        NO_ROOM,
        /** The network has none of it (or the bridge could not pay). */
        EMPTY,
        /** Something moved. */
        PULLED
    }

    /** The outcome of a pull and the count that left the network (0 unless pulled). */
    public record Result(Outcome outcome, long moved) {
    }

    /** What {@link #pinNext} did. */
    public enum AddOutcome {
        /** The player carries no pocket uplink, or is a spectator. */
        NO_UPLINK,
        /** The uplink is not bound to a network. */
        NO_NETWORK,
        /** The item is pinned already. */
        ALREADY,
        /** Every slot holds a pin. */
        FULL,
        /** The item is pinned now. */
        ADDED
    }

    /** The outcome of {@link #pinNext} and the slot the item is pinned in (-1 when it is not). */
    public record Added(AddOutcome outcome, int slot) {
    }

    /** Client to server: pin {@code key} in the wheel's first free slot (the terminal's entry menu). */
    public record AddPin(ItemKey key) implements CustomPacketPayload {
        public static final Type<AddPin> TYPE = new Type<>(MaxtechStorage.id("add_request_wheel_pin"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AddPin> STREAM_CODEC = StreamCodec
                .composite(ItemKey.STREAM_CODEC, AddPin::key, AddPin::new);

        @Override
        public Type<AddPin> type() {
            return TYPE;
        }
    }

    /** Client to server: the wheel key was pressed. */
    public record Open() implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(MaxtechStorage.id("open_request_wheel"));
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC = StreamCodec.unit(new Open());

        @Override
        public Type<Open> type() {
            return TYPE;
        }
    }

    /** Client to server: pull the pin in {@code slot} by {@code mode} ({@link Mode#index}). */
    public record Pull(int slot, int mode) implements CustomPacketPayload {
        public static final Type<Pull> TYPE = new Type<>(MaxtechStorage.id("pull_request_wheel"));
        public static final StreamCodec<ByteBuf, Pull> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT,
                Pull::slot, ByteBufCodecs.VAR_INT, Pull::mode, Pull::new);

        @Override
        public Type<Pull> type() {
            return TYPE;
        }
    }

    /** Client to server: pin {@code key} in {@code slot}, or empty the slot. */
    public record Pin(int slot, Optional<ItemKey> key) implements CustomPacketPayload {
        public static final Type<Pin> TYPE = new Type<>(MaxtechStorage.id("pin_request_wheel"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pin> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Pin::slot, ByteBufCodecs.optional(ItemKey.STREAM_CODEC), Pin::key, Pin::new);

        @Override
        public Type<Pin> type() {
            return TYPE;
        }
    }

    /** Server to client: the player's pins on the wheel to show; opens the wheel when it is not open. */
    public record State(List<Optional<ItemKey>> slots) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(MaxtechStorage.id("request_wheel_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(ItemKey.STREAM_CODEC).apply(ByteBufCodecs.list(WheelPins.SLOTS)), State::slots,
                State::new);

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    private RequestWheel() {
    }

    /** Registers the payloads; called once during mod construction. */
    static void register() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Open.TYPE, Open.STREAM_CODEC,
                (payload, player) -> {
                    if (player instanceof ServerPlayer server) {
                        open(server);
                    }
                });
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Pull.TYPE, Pull.STREAM_CODEC,
                (payload, player) -> {
                    if (player instanceof ServerPlayer server) {
                        tell(server, pull(server, payload.slot(), Mode.byIndex(payload.mode())));
                    }
                });
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Pin.TYPE, Pin.STREAM_CODEC,
                (payload, player) -> {
                    if (player instanceof ServerPlayer server
                            && pin(server, payload.slot(), payload.key().orElse(null))) {
                        send(server);
                    }
                });
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, AddPin.TYPE, AddPin.STREAM_CODEC,
                (payload, player) -> {
                    if (player instanceof ServerPlayer server) {
                        tell(server, pinNext(server, payload.key()));
                    }
                });
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, State.TYPE, State.STREAM_CODEC,
                (payload, player) -> WheelScreen.show(payload.slots()));
    }

    /** The uplink {@code player} carries, empty when none (or a spectator). */
    private static ItemStack uplink(ServerPlayer player) {
        return player.isSpectator() ? ItemStack.EMPTY : CarriedItems.find(player, PocketUplink.class);
    }

    private static @Nullable GlobalPos link(ItemStack uplink) {
        return uplink.isEmpty() ? null : uplink.get(ModDataComponents.WIRELESS_LINK.get());
    }

    /** {@code player}'s pins on the network their uplink is bound to; null without an uplink or a binding. */
    public static @Nullable WheelPins pins(ServerPlayer player) {
        GlobalPos link = link(uplink(player));
        return link == null ? null : WheelData.get(player.server).pins(player.getUUID(), link);
    }

    /**
     * Pins {@code key} in {@code slot} of {@code player}'s wheel, or empties the slot for null; false when the player
     * has no bound uplink or the slot is not on the wheel. Takes nothing from the network.
     */
    public static boolean pin(ServerPlayer player, int slot, @Nullable ItemKey key) {
        GlobalPos link = link(uplink(player));
        if (link == null) {
            return false;
        }
        WheelData data = WheelData.get(player.server);
        WheelPins pins = data.pins(player.getUUID(), link);
        if (!pins.set(slot, key)) {
            return false;
        }
        data.setPins(player.getUUID(), link, pins);
        return true;
    }

    /**
     * Pins {@code key} in the first free slot of {@code player}'s wheel, unless it is pinned already or every slot is
     * taken. Takes nothing from the network.
     */
    public static Added pinNext(ServerPlayer player, ItemKey key) {
        ItemStack uplink = uplink(player);
        if (uplink.isEmpty()) {
            return new Added(AddOutcome.NO_UPLINK, -1);
        }
        GlobalPos link = link(uplink);
        if (link == null) {
            return new Added(AddOutcome.NO_NETWORK, -1);
        }
        WheelData data = WheelData.get(player.server);
        WheelPins pins = data.pins(player.getUUID(), link);
        int free = -1;
        for (int slot = 0; slot < WheelPins.SLOTS; slot++) {
            ItemKey pinned = pins.get(slot);
            if (pinned == null) {
                free = free < 0 ? slot : free;
            } else if (pinned.equals(key)) {
                return new Added(AddOutcome.ALREADY, slot);
            }
        }
        if (free < 0) {
            return new Added(AddOutcome.FULL, -1);
        }
        pins.set(free, key);
        data.setPins(player.getUUID(), link, pins);
        return new Added(AddOutcome.ADDED, free);
    }

    /** Opens the wheel on the client with the player's pins, or says why it cannot. */
    static void open(ServerPlayer player) {
        if (!send(player)) {
            tell(player, new Result(uplink(player).isEmpty() ? Outcome.NO_UPLINK : Outcome.NO_NETWORK, 0));
        }
    }

    private static boolean send(ServerPlayer player) {
        WheelPins pins = pins(player);
        if (pins == null) {
            return false;
        }
        // A GameTest player has no connection to send to.
        if (player.connection != null) {
            Platform.get().network().sendToPlayer(player, new State(pins.asList()));
        }
        return true;
    }

    /**
     * Pulls the item pinned in {@code slot} out of the network {@code player}'s uplink is bound to, as much as
     * {@code mode} asks and the inventory has room for, into the inventory. Counts only what left the network.
     */
    public static Result pull(ServerPlayer player, int slot, Mode mode) {
        ItemStack uplink = uplink(player);
        if (uplink.isEmpty()) {
            return new Result(Outcome.NO_UPLINK, 0);
        }
        GlobalPos link = link(uplink);
        if (link == null) {
            return new Result(Outcome.NO_NETWORK, 0);
        }
        ItemKey key = WheelData.get(player.server).pins(player.getUUID(), link).get(slot);
        if (key == null) {
            return new Result(Outcome.NOT_PINNED, 0);
        }
        NetworkState network = UplinkReach.network(player, uplink, AccessLevel.FULL);
        if (network == null) {
            return new Result(Outcome.NO_ACCESS, 0);
        }
        ItemStack sample = key.toStack(1);
        long room = room(player.getInventory(), sample);
        if (room <= 0) {
            return new Result(Outcome.NO_ROOM, 0);
        }
        long wanted = switch (mode) {
            case STACK -> sample.getMaxStackSize();
            case ONE -> 1;
            case FILL -> room;
        };
        long moved = UplinkSupply.take(player, uplink, network, key, Math.min(wanted, room), false);
        if (moved <= 0) {
            return new Result(Outcome.EMPTY, 0);
        }
        ItemStack give = key.toStack((int) moved);
        player.getInventory().add(give);
        if (!give.isEmpty()) {
            // The room was counted just before; whatever still did not fit lands at the player's feet, never lost.
            player.drop(give, false);
        }
        return new Result(Outcome.PULLED, moved);
    }

    /** How many items like {@code sample} the main inventory (hotbar included) can still take. */
    public static long room(Inventory inventory, ItemStack sample) {
        long room = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack held = inventory.getItem(i);
            if (held.isEmpty()) {
                room += sample.getMaxStackSize();
            } else if (ItemStack.isSameItemSameComponents(held, sample)) {
                room += Math.max(0, held.getMaxStackSize() - held.getCount());
            }
        }
        return room;
    }

    private static void tell(ServerPlayer player, Added added) {
        Component message = switch (added.outcome()) {
            case NO_UPLINK -> Component.translatable(WheelContent.NONE_KEY);
            case NO_NETWORK -> Component.translatable(WheelContent.UNBOUND_KEY);
            case ALREADY -> Component.translatable(WheelContent.ALREADY_KEY, added.slot() + 1);
            case FULL -> Component.translatable(WheelContent.FULL_KEY);
            case ADDED -> Component.translatable(WheelContent.ADDED_KEY, added.slot() + 1);
        };
        // A GameTest player has no connection to send the message to.
        if (player.connection != null) {
            player.displayClientMessage(message, true);
        }
    }

    private static void tell(ServerPlayer player, Result result) {
        String key = switch (result.outcome()) {
            case NO_UPLINK -> WheelContent.NONE_KEY;
            case NO_NETWORK -> WheelContent.UNBOUND_KEY;
            case NO_ACCESS -> WheelContent.NO_ACCESS_KEY;
            case NO_ROOM -> WheelContent.NO_ROOM_KEY;
            case EMPTY -> WheelContent.EMPTY_KEY;
            case NOT_PINNED, PULLED -> null;
        };
        // A GameTest player has no connection to send the message to.
        if (key != null && player.connection != null) {
            player.displayClientMessage(Component.translatable(key), true);
        }
    }
}
