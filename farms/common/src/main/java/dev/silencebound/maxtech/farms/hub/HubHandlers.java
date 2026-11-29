package dev.silencebound.maxtech.farms.hub;

import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import java.util.List;
import net.minecraft.world.item.ItemStack;
// PLATFORM-LEAK: NeoForge's transfer types; Lib's handlers of its inventories are NeoForge handlers.
import net.neoforged.neoforge.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import net.neoforged.neoforge.transfer.fluid.FluidResource;
// PLATFORM-LEAK: see above.
import net.neoforged.neoforge.transfer.item.ItemResource;
// PLATFORM-LEAK: see above.
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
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

    /** Lib's handler of {@code tank}; public for the mixer, which builds its own fluid view. */
    public static ResourceHandler<FluidResource> fluids(FluidTank tank) {
        return bridge().fluids(tank);
    }

    /**
     * Puts every stack of {@code stacks} into slots {@code from} to {@code to} (exclusive) of {@code slots} through
     * Lib's machine view (roles ignored, filters and limits kept), all or nothing in {@code transaction}; see
     * {@code Handlers.insertAll}.
     */
    public static boolean insertAll(ItemSlots slots, int from, int to, List<ItemStack> stacks,
            TransactionContext transaction) {
        return bridge().insertAll(slots, from, to, stacks, transaction);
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

        /** {@code Handlers.fluids(tank)}. */
        ResourceHandler<FluidResource> fluids(FluidTank tank);

        /** {@code Handlers.insertAll(Handlers.machineItems(slots), from, to, stacks, transaction)}. */
        boolean insertAll(ItemSlots slots, int from, int to, List<ItemStack> stacks, TransactionContext transaction);

        /** {@code Handlers.machineTank(tank).extractExactly(key, amount, transaction)}. */
        boolean extractExactly(FluidTank tank, FluidKey key, long amount, TransactionContext transaction);
    }
}
