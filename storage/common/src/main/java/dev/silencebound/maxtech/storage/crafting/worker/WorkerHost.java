package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import java.util.List;
import net.minecraft.world.level.block.Block;

/**
 * A network device that runs Recipe Book recipes through {@link Worker}s (recipe book PR 5): an interface facing one
 * machine or, as a block, one per side that has a machine. Its network registers {@link #workers()} in its
 * {@code NetworkRecipes} when the device joins and drops them when it leaves; a device whose workers change (a machine
 * placed or broken next to it) calls {@code deviceLink().workersChanged()}. Server thread only.
 */
public interface WorkerHost extends NetworkDevice {
    /** The device's workers now; empty while it faces no machine. */
    List<? extends Worker> workers();

    /**
     * The blocks the device faces, machine or not, for auto-detection (a stonecutter or campfire is no machine, yet its
     * recipes are listed); read only when a Recipe Book lists detected recipes.
     */
    default List<Block> facedBlocks() {
        return List.of();
    }

    /** The device joined a network (it is that network's member now). Default: nothing. */
    default void joined() {
    }
}
