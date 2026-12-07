package dev.silencebound.maxtech.farms.hub;

import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
// PLATFORM-LEAK: NeoForge's transfer types; Lib's handlers of its inventories are NeoForge handlers.
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * Lib's transactional handlers of Lib inventories ({@code lib.neoforge.api.inventory.Handlers}), which only Farms'
 * NeoForge project can see; it installs them here during construction, so Farms' common code (hand use, the fluid port,
 * the capabilities' item view, a lab's rolls) moves fluids and items through Lib's own handlers. Installed once; any
 * thread.
 */
public final class HubHandlers {
    private static volatile @Nullable Bridge bridge;

    private HubHandlers() {
    }

    /** Sets the bridge; once, during mod construction. A second call throws {@link IllegalStateException}. */
    public static synchronized void install(Bridge source) {
        if (bridge != null) {
            throw new IllegalStateException("Hub handlers already installed");
        }
        bridge = source;
    }

    static ResourceHandler<ItemResource> items(ItemSlots slots) {
        return bridge().items(slots);
    }

    /**
     * Lib's machine view of {@code slots} ({@code Handlers.machineItems}): every slot by index, roles not applied, in
     * transactions; for a machine's own step, such as the bio-forge's finished smelt.
     */
    public static ResourceHandler<ItemResource> machineItems(ItemSlots slots) {
        return bridge().machineItems(slots);
    }

    /** Lib's item handler of {@code slots}, roles applied; for capabilities. */
    public static ResourceHandler<ItemResource> playerItems(ItemSlots slots) {
        return bridge().items(slots);
    }

    /** Lib's handler of {@code tank}; public for the mixer, which builds its own fluid view. */
    public static ResourceHandler<FluidResource> fluids(FluidTank tank) {
        return bridge().fluids(tank);
    }

    /** Takes exactly {@code amount} of {@code key} out of {@code tank} in {@code transaction}, or nothing. */
    public static boolean extractExactly(FluidTank tank, FluidKey key, long amount, TransactionContext transaction) {
        return bridge().extractExactly(tank, key, amount, transaction);
    }

    private static Bridge bridge() {
        Bridge source = bridge;
        if (source == null) {
            throw new IllegalStateException("Farms has not installed its hub handlers yet");
        }
        return source;
    }

    /** Lib's {@code Handlers}, passed through. */
    public interface Bridge {
        /** {@code Handlers.items(slots)}. */
        ResourceHandler<ItemResource> items(ItemSlots slots);

        /** {@code Handlers.machineItems(slots)}. */
        ResourceHandler<ItemResource> machineItems(ItemSlots slots);

        /** {@code Handlers.fluids(tank)}. */
        ResourceHandler<FluidResource> fluids(FluidTank tank);

        /** {@code Handlers.machineTank(tank).extractExactly(key, amount, transaction)}. */
        boolean extractExactly(FluidTank tank, FluidKey key, long amount, TransactionContext transaction);
    }
}
