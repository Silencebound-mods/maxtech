package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * What the CPU view and displays tell about one of Storage's own workers (recipe book PR 13): where it is and why it is
 * stuck. Read only when they build their rows after a status change, never polled. Server thread.
 */
public interface WorkerPlace extends Worker {
    /** The block the player looks for: the machine an interface works, the Crafter, the generator provider. */
    BlockPos pos();

    /** Why it is stuck, or null while it is not. */
    @Nullable
    StuckReason stuck();
}
