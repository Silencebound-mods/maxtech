package dev.silencebound.maxtech.lib.api.multiblock;

import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * Multiblocks in a level: queries and the hooks a member block calls. Each level keeps an index of position to
 * multiblock for the members of loaded cores, filled from the cores' saved member lists as they load and dropped when
 * the level unloads; a neighbour lookup is one map read.
 *
 * <p>
 * A member block calls {@link #onPlace} from {@code Block.onPlace}, {@link #onRemove} from {@code Block.onRemove} and
 * {@link #tick} from {@code Block.tick}. A placed block joins in O(1) or merges its neighbours into the oldest; a
 * broken one leaves at once and its multiblock fills again on its core's next block tick, once however many blocks
 * changed in that tick. Nothing ticks otherwise. Fills never load a chunk: known members in unloaded chunks stay
 * members.
 *
 * <p>
 * Server thread; on a client the hooks do nothing and the queries find nothing. Experimental.
 */
@ApiStatus.Experimental
public final class Multiblocks {
    private static @Nullable Backend backend;

    private Multiblocks() {
    }

    /**
     * The multiblock of {@code type} that the block at {@code pos} belongs to; empty when none or its core unloaded.
     */
    public static <S> Optional<Multiblock<S>> find(MultiblockType<S> type, Level level, BlockPos pos) {
        return backend().find(type, level, pos);
    }

    /**
     * The view of the core of {@code type} at {@code pos}; empty when no loaded core stands there. In a designated
     * conflict each core has its own view; {@link #find} answers the oldest core's.
     */
    public static <S> Optional<Multiblock<S>> core(MultiblockType<S> type, Level level, BlockPos pos) {
        return backend().core(type, level, pos);
    }

    /** From the member block's {@code onPlace}: the block at {@code pos} was set, joining or forming a multiblock. */
    public static void onPlace(MultiblockType<?> type, Level level, BlockPos pos) {
        backend().onPlace(type, level, pos);
    }

    /**
     * From the member block's {@code onRemove}: the block at {@code pos} changed. When the new block is no member of
     * {@code type} it leaves its multiblock, and the multiblock fills again on its core's next block tick.
     */
    public static void onRemove(MultiblockType<?> type, Level level, BlockPos pos) {
        backend().onRemove(type, level, pos);
    }

    /** From the member block's {@code tick}: runs the multiblock's waiting fill, if any. */
    public static void tick(MultiblockType<?> type, Level level, BlockPos pos) {
        backend().tick(type, level, pos);
    }

    /**
     * The type's limit for the multiblock at {@code pos} may have changed (research, an upgrade): lights or darkens
     * members now and tells the logic.
     */
    public static void updateLimit(MultiblockType<?> type, Level level, BlockPos pos) {
        backend().updateLimit(type, level, pos);
    }

    /** A new {@link MultiblockCore} for a member or core block entity of {@code type}. */
    public static <S> MultiblockCore<S> newCore(MultiblockType<S> type) {
        return backend().newCore(Objects.requireNonNull(type, "type"));
    }

    /** Sets what this class delegates to; Lib calls it once during init. */
    @ApiStatus.Internal
    public static void setBackend(Backend source) {
        backend = Objects.requireNonNull(source, "source");
    }

    private static Backend backend() {
        Backend current = backend;
        if (current == null) {
            throw new IllegalStateException("MaxTech Lib's multiblocks are not set up yet");
        }
        return current;
    }

    /** Lib's implementation of {@link Multiblocks}. */
    @ApiStatus.Internal
    public interface Backend {
        /** See {@link Multiblocks#find}. */
        <S> Optional<Multiblock<S>> find(MultiblockType<S> type, Level level, BlockPos pos);

        /** See {@link Multiblocks#core}. */
        <S> Optional<Multiblock<S>> core(MultiblockType<S> type, Level level, BlockPos pos);

        /** See {@link Multiblocks#onPlace}. */
        void onPlace(MultiblockType<?> type, Level level, BlockPos pos);

        /** See {@link Multiblocks#onRemove}. */
        void onRemove(MultiblockType<?> type, Level level, BlockPos pos);

        /** See {@link Multiblocks#tick}. */
        void tick(MultiblockType<?> type, Level level, BlockPos pos);

        /** See {@link Multiblocks#updateLimit}. */
        void updateLimit(MultiblockType<?> type, Level level, BlockPos pos);

        /** See {@link Multiblocks#newCore}. */
        <S> MultiblockCore<S> newCore(MultiblockType<S> type);
    }
}
