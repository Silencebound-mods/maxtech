package dev.silencebound.maxtech.lib.api.multiblock;

import org.jetbrains.annotations.ApiStatus;

/** How a multiblock finds the block that holds its state. */
@ApiStatus.Experimental
public enum CoreMode {
    /**
     * A core block is required ({@link MemberRole#CORE}); parts ({@link MemberRole#MEMBER}) join it. Cores never join
     * each other directly, so two cores side by side are two multiblocks; two cores reaching the same parts are a
     * conflict ({@link ConflictRule}). Parts that reach no core belong to no multiblock.
     */
    DESIGNATED,
    /**
     * Every member can hold the state: a lone block is a multiblock, two that touch merge into the one placed first,
     * and when the core breaks another member takes its state over.
     */
    ELECTED
}
