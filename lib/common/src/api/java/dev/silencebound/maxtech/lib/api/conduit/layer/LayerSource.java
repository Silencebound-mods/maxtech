package dev.silencebound.maxtech.lib.api.conduit.layer;

import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import org.jetbrains.annotations.ApiStatus;

/**
 * A place other than the player's inventory that a conduit layer can be linked to, registered with
 * {@link ConduitLayers#registerSource}. Storage's source is the network a layer is bound to by sneak-using it on a
 * controller. A layer linked to a source draws from that source only; an unlinked layer uses the player's inventory.
 * Lib asks the sources in registration order. Implementations are called on the server thread, except
 * {@link #appendHoverText}, which runs on either side.
 */
@ApiStatus.Experimental
public interface LayerSource {
    /** Whether {@code layer} is linked to this source; cheap, reads the stack only. */
    boolean links(ItemStack layer);

    /**
     * The store {@code player} reaches through {@code layer}'s link, or empty when the link is out of reach or the
     * player lacks the access. Only asked for a layer this source {@link #links}.
     */
    Optional<LayerStore> open(ServerPlayer player, ItemStack layer);

    /**
     * A sneak-use of the layer on a block: link it if the block is this source's (Storage: a controller). Return
     * {@link InteractionResult#PASS} to leave the use to the next source and the layer. Called on both sides; change
     * the stack only on the server.
     */
    default InteractionResult link(UseOnContext context) {
        return InteractionResult.PASS;
    }

    /** Lines about the link for the layer's tooltip; nothing by default. Either side. */
    default void appendHoverText(ItemStack layer, Consumer<Component> lines) {
    }
}
