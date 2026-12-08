package dev.silencebound.maxtech.lib.menu;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * An edit in a menu definition's label tab: the label the player typed or coloured in the open toolkit menu
 * {@code containerId}. The label's codec refuses text over {@link MachineLabel#MAX_LENGTH} characters and cleans what
 * it reads; the server cleans it again before the host's setter sees it. Registered by Lib's NeoForge entry point;
 * client to server.
 *
 * @param containerId
 *            the menu the edit was made in
 * @param label
 *            the label as edited
 */
public record LabelPayload(int containerId, MachineLabel label) implements CustomPacketPayload {
    public static final Type<LabelPayload> TYPE = new Type<>(MaxtechLib.id("menu_label"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LabelPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LabelPayload::containerId, MachineLabel.STREAM_CODEC, LabelPayload::label,
            LabelPayload::new);

    @Override
    public Type<LabelPayload> type() {
        return TYPE;
    }

    /**
     * Server handler (main thread): hands the label to the player's open menu if it is the toolkit menu the edit was
     * made in and the player is no spectator; anything else is dropped. True if the host's setter ran.
     */
    public static boolean receive(LabelPayload payload, Player player) {
        return !player.level().isClientSide() && !player.isSpectator()
                && player.containerMenu.containerId == payload.containerId()
                && player.containerMenu instanceof DefinedMenu<?> menu && menu.editLabel(player, payload.label());
    }
}
