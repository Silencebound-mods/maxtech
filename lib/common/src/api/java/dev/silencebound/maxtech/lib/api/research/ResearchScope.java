package dev.silencebound.maxtech.lib.api.research;

import org.jetbrains.annotations.ApiStatus;

/** Who shares progress in a tree ({@link TreeSpec.Builder#scope}). Immutable; any thread. */
@ApiStatus.Experimental
public enum ResearchScope {
    /** A team shares progress: the player's {@link dev.silencebound.maxtech.lib.api.team.Teams#teamOf} team. */
    TEAM,
    /** Every player has progress of their own, keyed by the player's UUID. */
    PLAYER
}
