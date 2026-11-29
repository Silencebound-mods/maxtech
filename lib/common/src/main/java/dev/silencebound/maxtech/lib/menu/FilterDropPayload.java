package dev.silencebound.maxtech.lib.menu;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * A recipe viewer's item dropped on ghost slot {@code slot} of filter {@code filter} in the open toolkit menu
 * {@code containerId}: only the key travels, no item moves. The key's stream codec refuses air and unknown items, so a
 * client can only name items that exist. Registered by Lib's NeoForge entry point; client to server.
 *
 * @param containerId
 *            the menu the drop was made in
 * @param filter
 *            the filter's position among its definition's filters
 * @param slot
 *            the ghost slot
 * @param key
 *            the dropped item, with its components
 */
public record FilterDropPayload(int containerId, int filter, int slot, ItemKey key) implements CustomPacketPayload {
    public static final Type<FilterDropPayload> TYPE = new Type<>(MaxtechLib.id("menu_filter_drop"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FilterDropPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FilterDropPayload::containerId, ByteBufCodecs.VAR_INT, FilterDropPayload::filter,
            ByteBufCodecs.VAR_INT, FilterDropPayload::slot, ItemKey.STREAM_CODEC, FilterDropPayload::key,
            FilterDropPayload::new);

    @Override
    public Type<FilterDropPayload> type() {
        return TYPE;
    }

    /**
     * Server handler (main thread): names the key in the player's open menu if it is the toolkit menu the drop was made
     * in; anything else is dropped. True if the filter took it.
     */
    public static boolean receive(FilterDropPayload payload, Player player) {
        return !player.level().isClientSide() && !player.isSpectator()
                && player.containerMenu.containerId == payload.containerId()
                && player.containerMenu instanceof DefinedMenu<?> menu
                && menu.dropOnFilter(player, payload.filter(), payload.slot(), payload.key());
    }
}
