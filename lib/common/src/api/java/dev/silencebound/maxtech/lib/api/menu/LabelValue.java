package dev.silencebound.maxtech.lib.api.menu;

import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import org.jetbrains.annotations.ApiStatus;

/**
 * Handle of a host's {@link MachineLabel}, synced for a label tab; declared with
 * {@link MenuDefinition.Builder#labelTab}. Reads with {@link MenuValueView#label(LabelValue)}; sent with
 * {@link MachineLabel#STREAM_CODEC}. Immutable; any thread.
 */
@ApiStatus.Experimental
public final class LabelValue extends MenuValue {
    LabelValue(int index) {
        super(index);
    }
}
