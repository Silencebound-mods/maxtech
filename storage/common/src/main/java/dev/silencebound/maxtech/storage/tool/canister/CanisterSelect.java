package dev.silencebound.maxtech.storage.tool.canister;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * Picking a canister's active slot: scrolling while sneaking with a canister in the main hand sends {@link Select} with
 * the scroll's direction, and the server moves the main hand canister's active slot one step and names it in the action
 * bar. The packet carries only a direction (its sign), so the client can only step; with no canister in the main hand,
 * or one with a single slot, nothing changes. Server thread.
 */
public final class CanisterSelect {
    /** Client to server: step the main hand canister's active slot forward ({@code step > 0}) or back. */
    public record Select(int step) implements CustomPacketPayload {
        public static final Type<Select> TYPE = new Type<>(MaxtechStorage.id("select_canister_slot"));
        public static final StreamCodec<ByteBuf, Select> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Select::new,
                Select::step);

        @Override
        public Type<Select> type() {
            return TYPE;
        }
    }

    private CanisterSelect() {
    }

    /** Registers the payload; called once during mod construction. */
    static void register() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Select.TYPE, Select.STREAM_CODEC,
                (payload, player) -> {
                    if (player instanceof ServerPlayer server) {
                        select(server, payload.step());
                    }
                });
    }

    /** Asks the server to step the main hand canister's slot; client side. */
    public static void send(int step) {
        Platform.get().network().sendToServer(new Select(Integer.signum(step)));
    }

    /** Steps {@code player}'s main hand canister one slot by {@code step}'s sign; whether the active slot changed. */
    public static boolean select(ServerPlayer player, int step) {
        ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (step == 0 || player.isSpectator() || !(stack.getItem() instanceof NetworkCanisterItem)) {
            return false;
        }
        CanisterContents contents = NetworkCanisterItem.contents(stack);
        if (contents.slots().size() < 2) {
            return false;
        }
        CanisterContents changed = contents.cycled(Integer.signum(step));
        stack.set(CanisterContent.CONTENTS.get(), changed);
        PocketUplinkItem.tell(player, Component.translatable(CanisterContent.SELECTED_KEY, changed.active() + 1,
                NetworkCanisterItem.describe(stack, changed.activeSlot())));
        return true;
    }
}
