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
            MemberConnections<?> connections = multiblocks.connections(type);
            if (connections != null && connections.writing()) {
                // A connection write of the same member: nothing changed for the multiblock.
                return;
            }
            long at = pos.asLong();
            index.placed(at, server.getGameTime());
            multiblocks.scheduleRefills(index);
            if (connections != null) {
                connections.markAround(at);
                connections.flush(at);
                // The placed block must not change its own state now; its block tick writes it.
                multiblocks.scheduleTick(at);
            }
        }
    }

    @Override
    public void onRemove(MultiblockType<?> type, Level level, BlockPos pos) {
        MultiblockIndex<?> index = existing(type, level);
        if (index == null) {
            return;
        }
        ServerLevel server = (ServerLevel) level;
        LevelMultiblocks multiblocks = LevelMultiblocks.of(server);
        MemberConnections<?> connections = multiblocks.connections(type);
        if (connections != null && connections.writing()) {
            return;
        }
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
        multiblocks.scheduleRefills(index);
        if (connections != null) {
            connections.markAround(at);
            connections.flush(MemberConnections.NONE);
        }
    }

    @Override
    public void tick(MultiblockType<?> type, Level level, BlockPos pos) {
        MultiblockIndex<?> index = existing(type, level);
        if (index == null) {
            return;
        }
        long at = pos.asLong();
        LevelMultiblocks multiblocks = LevelMultiblocks.of((ServerLevel) level);
        if (index.dirty(at)) {
            index.refill(at, level.getGameTime());
            multiblocks.scheduleRefills(index);
        }
        MemberConnections<?> connections = multiblocks.connections(type);
        if (connections != null) {
            connections.mark(at);
            connections.flush(MemberConnections.NONE);
        }
    }

    @Override
    public void updateLimit(MultiblockType<?> type, Level level, BlockPos pos) {
        MultiblockIndex<?> index = existing(type, level);
        if (index != null) {
            index.updateLimit(pos.asLong());
            MemberConnections<?> connections = LevelMultiblocks.of((ServerLevel) level).connections(type);
            if (connections != null) {
                connections.flush(MemberConnections.NONE);
            }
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
