package dev.silencebound.maxtech.lib.multiblock;

import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.level.LevelState;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * One level's multiblock indexes, one per type, in a {@link LevelState} slot: made on first use, dropped with the
 * level. Schedules the coalesced refills as block ticks at the cores and marks cores' chunks for saving when their
 * multiblock changes. Server thread.
 */
public final class LevelMultiblocks {
    private static final LevelState.Slot<LevelMultiblocks> SLOT = LevelState.slot(LevelMultiblocks::new);

    private final ServerLevel level;
    private final Reference2ObjectOpenHashMap<MultiblockType<?>, MultiblockIndex<?>> indexes = new Reference2ObjectOpenHashMap<>();
    private final Reference2ObjectOpenHashMap<MultiblockType<?>, MemberConnections<?>> connections = new Reference2ObjectOpenHashMap<>();
    private final BlockPos.MutableBlockPos tickCursor = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos saveCursor = new BlockPos.MutableBlockPos();

    private LevelMultiblocks(ServerLevel level) {
        this.level = level;
    }

    /** The level's multiblocks, made on first use. */
    public static LevelMultiblocks of(ServerLevel level) {
        return SLOT.get(level);
    }

    /** The level's multiblocks if any were made. */
    public static @Nullable LevelMultiblocks ifPresent(ServerLevel level) {
        return SLOT.getIfPresent(level);
    }

    /** The index of {@code type} in this level, made on first use. */
    public <S> MultiblockIndex<S> index(MultiblockType<S> type) {
        MultiblockIndex<S> index = indexIfPresent(type);
        if (index == null) {
            MemberConnections<S> members = type.connectedTextures() ? new MemberConnections<>(level, type) : null;
            index = new MultiblockIndex<>(type, new LevelGrid(level, type.members()),
                    new SavingLogic<>(type.logic(), members));
            indexes.put(type, index);
            if (members != null) {
                members.attach(index);
                connections.put(type, members);
            }
        }
        return index;
    }

    /** The connections kept for {@code type}; null when it has no connected textures or no index here yet. */
    @SuppressWarnings("unchecked") // index() puts each type with connections of that type.
    <S> @Nullable MemberConnections<S> connections(MultiblockType<S> type) {
        return (MemberConnections<S>) connections.get(type);
    }

    /** The index of {@code type} if one was made. */
    @SuppressWarnings("unchecked") // index() puts each type with an index of that type.
    public <S> @Nullable MultiblockIndex<S> indexIfPresent(MultiblockType<S> type) {
        return (MultiblockIndex<S>) indexes.get(type);
    }

    /**
     * Schedules a block tick at each core whose multiblock asked for a refill, unless one is scheduled already, so any
     * number of changes in a tick cost one fill. A core whose chunk is not loaded keeps its multiblock dirty until a
     * later change or tick there.
     */
    public void scheduleRefills(MultiblockIndex<?> index) {
        for (int i = 0; i < index.refillCount(); i++) {
            scheduleTick(index.refillAt(i));
        }
        index.clearRefills();
    }

    /** Schedules a block tick at {@code pos}, unless one is scheduled already or its chunk is not loaded. */
    void scheduleTick(long pos) {
        tickCursor.set(pos);
        if (!level.isLoaded(tickCursor)) {
            return;
        }
        Block block = level.getBlockState(tickCursor).getBlock();
        if (!level.getBlockTicks().hasScheduledTick(tickCursor, block)) {
            level.scheduleTick(tickCursor.immutable(), block, 1);
        }
    }

    /**
     * After a core's load: the connections its restore marked are written on the core's next block tick, since a block
     * entity must not change blocks while it loads.
     */
    void connectionsLater(MultiblockType<?> type, long core) {
        MemberConnections<?> members = connections(type);
        if (members != null && members.hasPending()) {
            scheduleTick(core);
        }
    }

    private void markForSaving(long core) {
        level.blockEntityChanged(saveCursor.set(core));
    }

    /** Marks every core a change touches for saving, then hands the event to the type's logic. */
    private final class SavingLogic<S> implements MultiblockLogic<S> {
        private final MultiblockLogic<S> logic;
        private final @Nullable MemberConnections<S> members;

        SavingLogic(MultiblockLogic<S> logic, @Nullable MemberConnections<S> members) {
            this.logic = logic;
            this.members = members;
        }

        @Override
        public void formed(Multiblock<S> multiblock) {
            markForSaving(multiblock.core());
            if (members != null) {
                members.markAll(multiblock);
            }
            logic.formed(multiblock);
        }

        @Override
        public void changed(Multiblock<S> multiblock, LongList added, LongList removed) {
            markForSaving(multiblock.core());
            if (members != null) {
                members.markAround(added);
                members.markAround(removed);
            }
            logic.changed(multiblock, added, removed);
        }

        @Override
        public void merged(Multiblock<S> survivor, Multiblock<S> absorbed) {
            markForSaving(survivor.core());
            if (members != null) {
                members.markAll(survivor);
            }
            // The absorbed core saves nothing from now on; its chunk must save again to drop its old record.
            markForSaving(absorbed.core());
            logic.merged(survivor, absorbed);
        }

        @Override
        public void split(Multiblock<S> original, List<Multiblock<S>> parts) {
            markForSaving(original.core());
            if (members != null) {
                members.markAll(original);
                for (int i = 0; i < parts.size(); i++) {
                    members.markAll(parts.get(i));
                }
            }
            for (int i = 0; i < parts.size(); i++) {
                markForSaving(parts.get(i).core());
            }
            logic.split(original, parts);
        }

        @Override
        public void unformed(Multiblock<S> multiblock) {
            markForSaving(multiblock.core());
            if (members != null) {
                members.markAll(multiblock);
            }
            logic.unformed(multiblock);
        }

        @Override
        public void coreMoved(Multiblock<S> multiblock, long oldCore) {
            markForSaving(multiblock.core());
            logic.coreMoved(multiblock, oldCore);
        }

        @Override
        public void limitChanged(Multiblock<S> multiblock, int oldLimit) {
            markForSaving(multiblock.core());
            logic.limitChanged(multiblock, oldLimit);
        }
    }
}
