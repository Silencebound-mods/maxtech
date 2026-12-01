package dev.silencebound.maxtech.lib.multiblock;

import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRule;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * A level as a {@link MultiblockGrid}: a position is loaded when its chunk is ({@code Level.isLoaded}, which never
 * loads one), and its role is the type's member rule on the block state there. One reused cursor, no allocation. Server
 * thread.
 */
final class LevelGrid implements MultiblockGrid {
    private final ServerLevel level;
    private final MemberRule rule;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    LevelGrid(ServerLevel level, MemberRule rule) {
        this.level = level;
        this.rule = rule;
    }

    @Override
    public boolean isLoaded(long pos) {
        return level.isLoaded(cursor.set(pos));
    }

    @Override
    public MemberRole role(long pos) {
        return rule.role(level.getBlockState(cursor.set(pos)));
    }
}
