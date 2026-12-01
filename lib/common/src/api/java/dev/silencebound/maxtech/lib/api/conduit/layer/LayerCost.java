package dev.silencebound.maxtech.lib.api.conduit.layer;

import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;

/**
 * A price a mod puts on conduit layer runs, registered with {@link ConduitLayers#registerCost}; Lib's layer itself is
 * free. Storage charges MU from the layer's battery per piece laid and per block dug. Before a run Lib asks every cost
 * with {@link #refusal}, and lays nothing if any refuses; after the run it calls {@link #pay} with what was really
 * done. Server thread, except the display methods, which run on either side.
 */
@ApiStatus.Experimental
public interface LayerCost {
    /**
     * Why {@code player} cannot pay for a run of {@code pieces} placed conduits and {@code dug} dug blocks with
     * {@code layer}, or empty when they can.
     */
    Optional<Component> refusal(ServerPlayer player, ItemStack layer, int pieces, int dug);

    /** Takes the price of {@code pieces} placed conduits and {@code dug} dug blocks, at most what was checked. */
    void pay(ServerPlayer player, ItemStack layer, int pieces, int dug);

    /** Lines for the layer's tooltip (Storage: the charge); nothing by default. Either side. */
    default void appendHoverText(ItemStack layer, Consumer<Component> lines) {
    }

    /**
     * The width of the layer's item bar out of 13, or -1 for no bar (the default). The first cost with a bar draws it.
     * Either side.
     */
    default int barWidth(ItemStack layer) {
        return -1;
    }

    /** The bar's RGB colour, read when {@link #barWidth} is not -1. */
    default int barColour(ItemStack layer) {
        return 0xFFFFFF;
    }
}
