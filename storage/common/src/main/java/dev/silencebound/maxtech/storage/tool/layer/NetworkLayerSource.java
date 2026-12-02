package dev.silencebound.maxtech.storage.tool.layer;

import dev.silencebound.maxtech.lib.api.conduit.layer.LayerSource;
import dev.silencebound.maxtech.lib.api.conduit.layer.LayerStore;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkReach;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

/**
 * The network a cable layer is bound to, as Lib's layer source: bound like the pocket tools (sneak-use on a controller
 * core), reached on the same terms ({@link UplinkReach}, full access, since the layer takes items out), and every piece
 * and dug block moves in one NeoForge transaction against the network (PRD 7.2). Server thread.
 */
final class NetworkLayerSource implements LayerSource {
    @Override
    public boolean links(ItemStack layer) {
        return layer.has(ModDataComponents.WIRELESS_LINK.get());
    }

    @Override
    public Optional<LayerStore> open(ServerPlayer player, ItemStack layer) {
        NetworkState network = UplinkReach.network(player, layer, AccessLevel.FULL);
        return network == null ? Optional.empty() : Optional.of(new NetworkStore(network, player));
    }

    @Override
    public InteractionResult link(UseOnContext context) {
        if (!(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof ControllerBlockEntity)) {
            return InteractionResult.PASS;
        }
        PocketUplinkItem.bind(context);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack layer, Consumer<Component> lines) {
        PocketUplinkItem.appendLink(layer, lines);
    }

    /** One use's view of the network, acting as {@code player}. */
    private record NetworkStore(NetworkState network, ServerPlayer player) implements LayerStore {
        @Override
        public long count(ItemKey item) {
            try (Transaction transaction = Transaction.openRoot()) {
                return network.extract(network.storedKey(item), Long.MAX_VALUE, transaction, player);
            }
        }

        @Override
        public int take(ItemKey item, int amount) {
            try (Transaction transaction = Transaction.openRoot()) {
                long taken = network.extract(network.storedKey(item), amount, transaction, player);
                transaction.commit();
                return (int) taken;
            }
        }

        @Override
        public int give(ItemKey item, int amount) {
            try (Transaction transaction = Transaction.openRoot()) {
                long stored = network.insert(network.storedKey(item), amount, transaction, player);
                transaction.commit();
                return (int) stored;
            }
        }
    }
}
