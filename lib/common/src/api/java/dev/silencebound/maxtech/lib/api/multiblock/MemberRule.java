package dev.silencebound.maxtech.lib.api.multiblock;

import java.util.Objects;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;

/**
 * Which blocks belong to a {@link MultiblockType}, by block state. Called on the server thread for every block a fill
 * reads, so it must be cheap and allocation-free (a tag or block check); never null.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface MemberRule {
    /** What the block in {@code state} is to the type. */
    MemberRole role(BlockState state);

    /** Every block in {@code members} is a member; for {@link CoreMode#ELECTED} types. */
    static MemberRule tag(TagKey<Block> members) {
        Objects.requireNonNull(members, "members");
        return state -> state.is(members) ? MemberRole.MEMBER : MemberRole.NONE;
    }

    /**
     * Blocks in {@code cores} are cores and the other blocks in {@code parts} are parts; for
     * {@link CoreMode#DESIGNATED} types.
     */
    static MemberRule tags(TagKey<Block> cores, TagKey<Block> parts) {
        Objects.requireNonNull(cores, "cores");
        Objects.requireNonNull(parts, "parts");
        return state -> state.is(cores) ? MemberRole.CORE : state.is(parts) ? MemberRole.MEMBER : MemberRole.NONE;
    }
}
