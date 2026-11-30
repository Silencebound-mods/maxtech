package dev.silencebound.maxtech.storage.tool.uplink;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.controller.module.DimensionBridge;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
// PLATFORM-LEAK: takes run in a NeoForge transaction, like every Storage transfer (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;

/**
 * Building items for builder and tool mods (Building Gadgets 2, Construction Wands) out of the network a carried pocket
 * uplink reaches: the {@link UplinkReach} rules with full access, the network's energy per operation and, across
 * dimensions, the bridge's surcharge. Each take is one root transaction that counts only what moved; a simulated take
 * rolls it back, so it moves and charges nothing. Server thread.
 */
public final class UplinkSupply {
    private UplinkSupply() {
    }

    /** The network {@code uplink}, carried by {@code player}, takes building items from; null when none. */
    public static @Nullable NetworkState network(ServerPlayer player, ItemStack uplink) {
        if (!(uplink.getItem() instanceof PocketUplinkItem) || player.isSpectator()) {
            return null;
        }
        return UplinkReach.network(player, uplink, AccessLevel.FULL);
    }

    /**
     * Takes up to {@code amount} of {@code key} out of {@code network} for {@code player}; returns the count that moved
     * (or would move, when {@code simulate}), 0 when the network or the bridge cannot pay.
     */
    public static long take(ServerPlayer player, ItemStack uplink, NetworkState network, ItemKey key, long amount,
            boolean simulate) {
        if (amount <= 0) {
            return 0;
        }
        boolean crossing = UplinkReach.crossing(player, uplink);
        try (Transaction transaction = Transaction.openRoot()) {
            // A simulated take is not the player's: the ledger records only what left the network.
            long taken = simulate
                    ? network.extract(network.kindKey(key), amount, transaction)
                    : network.extract(network.kindKey(key), amount, transaction, player);
            if (taken <= 0 || (crossing && !DimensionBridge.pay(network, transaction))) {
                return 0;
            }
            if (!simulate) {
                transaction.commit();
            }
            return taken;
        }
    }
}
