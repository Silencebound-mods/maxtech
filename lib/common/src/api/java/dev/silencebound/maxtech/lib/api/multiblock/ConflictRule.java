package dev.silencebound.maxtech.lib.api.multiblock;

import org.jetbrains.annotations.ApiStatus;

/** What happens when two or more {@link CoreMode#DESIGNATED designated} cores reach the same parts. */
@ApiStatus.Experimental
public enum ConflictRule {
    /** None of the cores works until all but one are gone (the default, as Storage's crafting CPUs). */
    NONE_WORK,
    /** The core placed first works with all the parts; the others stay unformed. */
    OLDEST_WINS
}
