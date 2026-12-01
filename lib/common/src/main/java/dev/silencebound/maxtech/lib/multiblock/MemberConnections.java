package dev.silencebound.maxtech.lib.multiblock;

import dev.silencebound.maxtech.lib.api.multiblock.ConnectedFaces;
import dev.silencebound.maxtech.lib.api.multiblock.JoinRule;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jspecify.annotations.Nullable;

/**
 * Keeps the {@link MultiblockConnections} of one connected-texture type's members in one level. Events mark the
 * positions whose connections may have changed; the hook that caused them writes the marked ones once the index has
 * settled ({@link #flush}), only where the bits differ. A side is connected when the neighbour belongs to the same
 * formed multiblock and the type's {@link JoinRule} joins them; a side towards an unloaded block keeps its bit. Server
 * thread; no allocation per write.
 */
final class MemberConnections<S> {
    /** Placed positions are written later, on their own block tick; this marks none. */
    static final long NONE = Long.MIN_VALUE;
    /**
     * Flags for a connection change: tell clients only; no neighbour or shape updates, no drops (as Storage's CPU
     * blocks).
     */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final Direction[] SIDES = Direction.values();

    private final ServerLevel level;
    private final MultiblockType<S> type;
    private final JoinRule join;
    private final LongOpenHashSet pending = new LongOpenHashSet();
    private final LongArrayList batch = new LongArrayList();
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
    private @Nullable MultiblockIndex<S> index;
    private boolean writing;

    MemberConnections(ServerLevel level, MultiblockType<S> type) {
        this.level = level;
        this.type = type;
        this.join = type.joinRule();
    }

    void attach(MultiblockIndex<S> index) {
        this.index = index;
    }

    /** Whether connections are being written now; the member hooks then have nothing to do for them. */
    boolean writing() {
        return writing;
    }

    boolean hasPending() {
        return !pending.isEmpty();
    }

    void mark(long pos) {
        pending.add(pos);
    }

    /** Marks {@code pos} and its six neighbours. */
    void markAround(long pos) {
        pending.add(pos);
        for (Direction side : SIDES) {
            pending.add(BlockPos.offset(pos, side));
        }
    }

    void markAround(LongCollection positions) {
        for (LongIterator it = positions.iterator(); it.hasNext();) {
            markAround(it.nextLong());
        }
    }

    /** Marks every member of {@code multiblock}, active and dark. */
    void markAll(Multiblock<S> multiblock) {
        pending.addAll(multiblock.members());
        pending.addAll(multiblock.darkMembers());
    }

    /** Writes the marked positions but {@code skip} (a block being placed, which must not change its own state). */
    void flush(long skip) {
        if (writing || index == null) {
            return;
        }
        writing = true;
        try {
            // A write never marks more, but loop in case a logic placed something while it ran.
            while (!pending.isEmpty()) {
                batch.clear();
                batch.addAll(pending);
                pending.clear();
                for (int i = 0; i < batch.size(); i++) {
                    long pos = batch.getLong(i);
                    if (pos != skip) {
                        refresh(index, pos);
                    }
                }
            }
        } finally {
            writing = false;
        }
    }

    /** Two views of one multiblock name the same core (only one multiblock has its core at a position). */
    private static <S> boolean sameMultiblock(@Nullable Multiblock<S> a, @Nullable Multiblock<S> b) {
        return a != null && b != null && a.core() == b.core();
    }

    private void refresh(MultiblockIndex<S> index, long pos) {
        at.set(pos);
        if (!level.isLoaded(at)) {
            return;
        }
        BlockState state = level.getBlockState(at);
        if (type.members().role(state) == MemberRole.NONE) {
            return;
        }
        boolean inState = MultiblockConnections.hasProperties(state);
        BooleanProperty formedProperty = MultiblockConnections.formed();
        boolean hasFormed = state.hasProperty(formedProperty);
        MultiblockConnections.Holder holder = null;
        BlockEntity entity = null;
        if (!inState && state.hasBlockEntity()) {
            entity = level.getBlockEntity(at);
            if (entity instanceof MultiblockConnections.Holder found) {
                holder = found;
            }
        }
        if (!inState && holder == null && !hasFormed) {
            return;
        }
        int current = inState ? MultiblockConnections.mask(state) : holder != null ? holder.connections() : 0;
        Multiblock<S> multiblock = index.at(pos);
        boolean formed = multiblock != null && multiblock.formed();
        int wanted = 0;
        for (Direction side : SIDES) {
            int bit = ConnectedFaces.connection(side);
            next.setWithOffset(at, side);
            long key = next.asLong();
            if (!level.isLoaded(next)) {
                wanted |= current & bit;
            } else if (formed && join.joins(pos, side, key) && sameMultiblock(multiblock, index.at(key))) {
                wanted |= bit;
            }
        }
        if (holder != null && entity != null && holder.connections() != wanted) {
            holder.setConnections(wanted);
            entity.setChanged();
            level.sendBlockUpdated(entity.getBlockPos(), state, state, Block.UPDATE_CLIENTS);
        }
        BlockState updated = MultiblockConnections.withMask(state, wanted);
        if (hasFormed) {
            updated = updated.setValue(formedProperty, formed);
        }
        if (!updated.equals(state)) {
            level.setBlock(at.immutable(), updated, FLAGS);
        }
    }
}
