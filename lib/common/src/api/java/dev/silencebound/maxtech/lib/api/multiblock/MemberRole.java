package dev.silencebound.maxtech.lib.api.multiblock;

import org.jetbrains.annotations.ApiStatus;

/** What a block is to a {@link MultiblockType}. */
@ApiStatus.Experimental
public enum MemberRole {
    /** Not part of this type's multiblocks. */
    NONE,
    /** A member; in {@link CoreMode#DESIGNATED} mode a part, in {@link CoreMode#ELECTED} mode any member. */
    MEMBER,
    /** A designated core; an {@link CoreMode#ELECTED} type treats it as a plain member. */
    CORE
}
