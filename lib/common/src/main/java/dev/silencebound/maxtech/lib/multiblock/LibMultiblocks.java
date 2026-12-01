package dev.silencebound.maxtech.lib.multiblock;

import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** Lib's {@link Multiblocks.Backend}: the hooks and queries over {@link LevelMultiblocks}. Server thread. */
public final class LibMultiblocks implements Multiblocks.Backend {
    @Override
    public <S> Optional<Multiblock<S>> find(MultiblockType<S> type, Level level, BlockPos pos) {
        MultiblockIndex<S> index = existing(type, level);
        return index == null ? Optional.empty() : index.multiblock(pos.asLong());
    }

    @Override
    public <S> Optional<Multiblock<S>> core(MultiblockType<S> type, Level level, BlockPos pos) {
        MultiblockIndex<S> index = existing(type, level);
        return index == null ? Optional.empty() : index.core(pos.asLong());
    }

    @Override
    public void onPlace(MultiblockType<?> type, Level level, BlockPos pos) {
        if (level instanceof ServerLevel server) {
            LevelMultiblocks multiblocks = LevelMultiblocks.of(server);
            MultiblockIndex<?> index = multiblocks.index(type);
            index.placed(pos.asLong(), server.getGameTime());
            multiblocks.scheduleRefills(index);
        }
    }

    @Override
    public void onRemove(MultiblockType<?> type, Level level, BlockPos pos) {
        MultiblockIndex<?> index = existing(type, level);
        if (index == null) {
            return;
        }
        ServerLevel server = (ServerLevel) level;
        long at = pos.asLong();
        // onRemove runs after the new block is set, so the level answers what stands there now.
        MemberRole role = type.members().role(level.getBlockState(pos));
        boolean designated = type.coreMode() == CoreMode.DESIGNATED;
        if (role != MemberRole.NONE) {
            if (!designated || (role == MemberRole.CORE) == index.isCore(at)) {
                // Still the same kind of member (another block of the type, or a block state change).
                return;
            }
            index.removed(at);
            index.placed(at, server.getGameTime());
        } else {
            index.removed(at);
        }
        LevelMultiblocks multiblocks = LevelMultiblocks.ifPresent(server);
        if (multiblocks != null) {
            multiblocks.scheduleRefills(index);
        }
    }

    @Override
    public void tick(MultiblockType<?> type, Level level, BlockPos pos) {
        MultiblockIndex<?> index = existing(type, level);
        long at = pos.asLong();
        if (index != null && index.dirty(at)) {
            index.refill(at, level.getGameTime());
            LevelMultiblocks multiblocks = LevelMultiblocks.ifPresent((ServerLevel) level);
            if (multiblocks != null) {
                multiblocks.scheduleRefills(index);
            }
        }
    }

    @Override
    public void updateLimit(MultiblockType<?> type, Level level, BlockPos pos) {
        MultiblockIndex<?> index = existing(type, level);
        if (index != null) {
            index.updateLimit(pos.asLong());
        }
    }

    @Override
    public <S> MultiblockCore<S> newCore(MultiblockType<S> type) {
        return new CoreHolder<>(type);
    }

    private static <S> @Nullable MultiblockIndex<S> existing(MultiblockType<S> type, Level level) {
        if (!(level instanceof ServerLevel server)) {
            return null;
        }
        LevelMultiblocks multiblocks = LevelMultiblocks.ifPresent(server);
        return multiblocks == null ? null : multiblocks.indexIfPresent(type);
    }
}
