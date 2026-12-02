package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import java.util.List;
import java.util.Optional;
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

    /**
     * The worker types it runs that the recipe editor's pick list offers: its machine (or any Crafter) and its group
     * label, if it has one. Read when the editor asks, never per tick.
     */
    List<WorkerType> offers();

    /** {@code text} as a group label, or empty when it is blank or longer than {@link WorkerType.Target#MAX_LABEL}. */
    static Optional<String> groupLabel(String text) {
        return text.isBlank() || text.length() > WorkerType.Target.MAX_LABEL ? Optional.empty() : Optional.of(text);
    }
}
