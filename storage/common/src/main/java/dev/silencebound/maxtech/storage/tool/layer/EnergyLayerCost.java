package dev.silencebound.maxtech.storage.tool.layer;

import dev.silencebound.maxtech.lib.api.conduit.layer.LayerCost;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.energy.ItemEnergy;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * The cable layer's MU battery as Lib's layer cost: {@code tools.layer.energyPerCable} per cable laid and
 * {@code tools.layer.energyPerDug} per block dug or covered, from a battery any FE charger fills ({@code LayerSetup}).
 * A run the charge does not pay for is refused whole.
 */
public final class EnergyLayerCost implements LayerCost {
    private static final int BAR_COLOUR = 0x46B2BD;

    /** MU the layer holds when full, from config; any thread. */
    public static int capacity() {
        return (int) StorageServerConfig.loadedOr(() -> StorageServerConfig.LAYER_ENERGY_CAPACITY.getAsInt(), 0);
    }

    /** MU per transfer a charger may put in, from config; any thread. */
    public static int maxInput() {
        return (int) StorageServerConfig.loadedOr(() -> StorageServerConfig.LAYER_MAX_INPUT.getAsInt(), 0);
    }

    /** MU per cable laid, from config; any thread. */
    public static int energyPerCable() {
        return (int) StorageServerConfig.loadedOr(() -> StorageServerConfig.LAYER_ENERGY_PER_CABLE.getAsInt(), 0);
    }

    /** MU per block dug or covered, from config; any thread. */
    public static int energyPerDug() {
        return (int) StorageServerConfig.loadedOr(() -> StorageServerConfig.LAYER_ENERGY_PER_DUG.getAsInt(), 0);
    }

    /** MU in {@code stack}; 0 when never charged. */
    public static int energy(ItemStack stack) {
        return ItemEnergy.getInt(stack, LayerContent.ENERGY.get());
    }

    /** MU a run of {@code pieces} cables and {@code dug} dug blocks costs. */
    public static long price(int pieces, int dug) {
        return (long) pieces * energyPerCable() + (long) dug * energyPerDug();
    }

    @Override
    public Optional<Component> refusal(ServerPlayer player, ItemStack layer, int pieces, int dug) {
        long price = price(pieces, dug);
        int energy = energy(layer);
        return price <= energy
                ? Optional.empty()
                : Optional.of(Component.translatable(LayerContent.NO_POWER_KEY, price, energy));
    }

    @Override
    public void pay(ServerPlayer player, ItemStack layer, int pieces, int dug) {
        long price = price(pieces, dug);
        if (price > 0) {
            ItemEnergy.setInt(layer, LayerContent.ENERGY.get(), (int) Math.max(0, energy(layer) - price));
        }
    }

    @Override
    public void appendHoverText(ItemStack layer, Consumer<Component> lines) {
        lines.accept(Component.translatable(LayerContent.ENERGY_KEY, energy(layer), capacity()));
    }

    @Override
    public int barWidth(ItemStack layer) {
        int capacity = capacity();
        return capacity <= 0 ? 0 : Mth.clamp(Math.round(13.0F * energy(layer) / capacity), 0, 13);
    }

    @Override
    public int barColour(ItemStack layer) {
        return BAR_COLOUR;
    }
}
