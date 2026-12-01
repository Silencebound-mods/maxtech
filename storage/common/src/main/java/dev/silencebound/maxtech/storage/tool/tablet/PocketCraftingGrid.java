package dev.silencebound.maxtech.storage.tool.tablet;

/**
 * An item that opens the crafting tablet's grid ({@link CraftingTabletMenu}) over its bound network: the crafting
 * tablet and the universal terminal. Each says what its charge holds and what one network operation costs, from config.
 */
public interface PocketCraftingGrid {
    /** FE the item holds when full; any thread. */
    int gridCapacity();

    /** FE one pull from or return to the network, or one job request, costs; any thread. */
    int gridEnergyPerOperation();
}
