package dev.silencebound.maxtech.lib.api.multiblock;

import org.jetbrains.annotations.ApiStatus;

/** The shape a {@link MultiblockType}'s members may take; only {@link FreeForm} so far, fixed patterns follow. */
@ApiStatus.Experimental
public sealed interface MultiblockShape permits FreeForm {
}
