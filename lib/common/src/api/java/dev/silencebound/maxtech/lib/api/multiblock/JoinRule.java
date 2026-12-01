package dev.silencebound.maxtech.lib.api.multiblock;

import net.minecraft.core.Direction;
import org.jetbrains.annotations.ApiStatus;

/**
 * Whether two neighbouring members join one multiblock, beyond both being members. Must be symmetric (the answer from
 * {@code to} back towards {@code from} is the same) and cheap: a fill asks it up to six times per member. Server
 * thread; never null.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface JoinRule {
    /** Members join on every face, as Storage's controller and crafting CPU blocks. */
    JoinRule FACES = (from, side, to) -> true;

    /**
     * Whether the member at {@code from} joins the member at {@code to}, its neighbour on {@code side} (positions as
     * {@code BlockPos.asLong()}).
     */
    boolean joins(long from, Direction side, long to);
}
