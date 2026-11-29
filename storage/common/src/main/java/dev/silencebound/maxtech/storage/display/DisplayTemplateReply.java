package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * Server to client: what became of a {@link DisplayTemplateSave} from the display menu {@code containerId}, sent once
 * per save to the player who saved. {@code saved} false carries the reason the server refused it (the first problem
 * under the server's limits, no access, too fast), which the editor shows on its error line.
 */
public record DisplayTemplateReply(int containerId, boolean saved, Component reason) implements CustomPacketPayload {
    public static final Type<DisplayTemplateReply> TYPE = new Type<>(MaxtechStorage.id("display_template_reply"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DisplayTemplateReply> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DisplayTemplateReply::containerId, ByteBufCodecs.BOOL, DisplayTemplateReply::saved,
            ComponentSerialization.TRUSTED_STREAM_CODEC, DisplayTemplateReply::reason, DisplayTemplateReply::new);

    @Override
    public Type<DisplayTemplateReply> type() {
        return TYPE;
    }

    /** The client's handler: hands the answer to the open display menu it names; public for tests. */
    public static void handle(DisplayTemplateReply reply, Player player) {
        if (player.containerMenu instanceof DisplayMenu menu && menu.containerId == reply.containerId) {
            menu.acceptTemplateReply(reply);
        }
    }
}
