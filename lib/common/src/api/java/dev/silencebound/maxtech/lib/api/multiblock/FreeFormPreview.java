package dev.silencebound.maxtech.lib.api.multiblock;

import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;

/**
 * The preview of a free-form type: the growth frontier (every free cell next to a shown member on a face the type's
 * {@link JoinRule} joins, not touching another multiblock of the type, and accepted by the type's {@link CellRule}),
 * whether one more block helps, and the needs lines. No growth while the multiblock does not work. Without a rule of
 * its own a preview uses the standard ones: any free cell, helps while one more member would be active, and the lines
 * of {@link #standardNeeds}. Immutable; called on the server thread.
 */
@ApiStatus.Experimental
public final class FreeFormPreview<S> implements PreviewSource<S> {
    /** Lang key of the line for a designated conflict. */
    public static final String CONFLICT_KEY = "gui.maxtech_lib.multiblock_need.conflict";
    /** Lang key of the line for members over the limit; args: active members, limit, dark members. */
    public static final String DARK_KEY = "gui.maxtech_lib.multiblock_need.dark";
    /** Lang key of the line for a multiblock at its limit; args: members, limit. */
    public static final String FULL_KEY = "gui.maxtech_lib.multiblock_need.full";
    /** Lang key of the line for room left; args: members, limit, room. */
    public static final String ROOM_KEY = "gui.maxtech_lib.multiblock_need.room";
    private static final Direction[] SIDES = Direction.values();

    private final CellRule<S> cells;
    private final HelpRule<S> helps;
    private final NeedRule<S> needs;

    private FreeFormPreview(Builder<S> builder) {
        this.cells = builder.cells;
        this.helps = builder.helps;
        this.needs = builder.needs;
    }

    /** A preview with the standard rules. */
    public static <S> FreeFormPreview<S> standard() {
        return new Builder<S>().build();
    }

    /** Starts a preview with the standard rules, to replace some. */
    public static <S> Builder<S> builder() {
        return new Builder<>();
    }

    @Override
    public void preview(ServerLevel level, Multiblock<S> multiblock, LongList members, BlockState held, Sink out) {
        boolean works = multiblock.formed() && !multiblock.conflict();
        if (works) {
            frontier(level, multiblock, members, out);
        }
        out.helps(works && helps.helps(multiblock, held));
        needs.needs(multiblock, out);
    }

    private void frontier(ServerLevel level, Multiblock<S> multiblock, LongList members, Sink out) {
        MultiblockType<S> type = multiblock.type();
        JoinRule join = type.joinRule();
        LongOpenHashSet seen = new LongOpenHashSet(members);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < members.size() && !out.growthFull(); i++) {
            long pos = members.getLong(i);
            for (Direction side : SIDES) {
                long next = BlockPos.offset(pos, side);
                if (!seen.add(next) || !join.joins(pos, side, next) || !free(level, at.set(next))
                        || touchesOther(level, multiblock, next, at) || !cells.open(level, multiblock, next)) {
                    continue;
                }
                out.growth(next);
                if (out.growthFull()) {
                    return;
                }
            }
        }
    }

    /** Whether a block can be placed at {@code at}: loaded and replaceable (air, grass, water). */
    private static boolean free(ServerLevel level, BlockPos at) {
        return level.isLoaded(at) && level.getBlockState(at).canBeReplaced();
    }

    /** Whether a block at {@code cell} would also touch a member of another multiblock of the type, joining the two. */
    private static <S> boolean touchesOther(ServerLevel level, Multiblock<S> multiblock, long cell,
            BlockPos.MutableBlockPos at) {
        for (Direction side : SIDES) {
            long next = BlockPos.offset(cell, side);
            if (multiblock.contains(next)) {
                continue;
            }
            Multiblock<S> other = Multiblocks.find(multiblock.type(), level, at.set(next)).orElse(null);
            if (other != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Adds the standard lines of {@code multiblock}: a conflict, members over the limit, a multiblock at its limit, or
     * how much room is left.
     */
    public static <S> void standardNeeds(Multiblock<S> multiblock, Sink out) {
        int active = multiblock.members().size();
        int dark = multiblock.darkMembers().size();
        int limit = multiblock.limit();
        if (multiblock.conflict()) {
            out.need(Need.of(CONFLICT_KEY, BlockInfoSink.Tone.BAD));
        } else if (dark > 0) {
            out.need(Need.of(DARK_KEY, BlockInfoSink.Tone.BAD, active, limit, dark));
        } else if (active >= limit) {
            out.need(Need.of(FULL_KEY, BlockInfoSink.Tone.WARN, active, limit));
        } else {
            out.need(Need.of(ROOM_KEY, BlockInfoSink.Tone.GOOD, active, limit, limit - active));
        }
    }

    /** Whether the held block may stand in a free cell next to the multiblock; the standard rule takes any. */
    @ApiStatus.Experimental
    @FunctionalInterface
    public interface CellRule<S> {
        /** Whether the free cell {@code cell} ({@code BlockPos.asLong()}) next to {@code multiblock} is shown. */
        boolean open(ServerLevel level, Multiblock<S> multiblock, long cell);
    }

    /**
     * Whether one more of the held block raises what the multiblock can do; the standard rule: while one more member
     * would be active (under the limit).
     */
    @ApiStatus.Experimental
    @FunctionalInterface
    public interface HelpRule<S> {
        /** Whether one more block in state {@code held} helps the working {@code multiblock}. */
        boolean helps(Multiblock<S> multiblock, BlockState held);
    }

    /** The multiblock's lines; the standard rule is {@link FreeFormPreview#standardNeeds(Multiblock, Sink)}. */
    @ApiStatus.Experimental
    @FunctionalInterface
    public interface NeedRule<S> {
        /** Adds the lines of {@code multiblock} to {@code out}. */
        void needs(Multiblock<S> multiblock, Sink out);
    }

    /** Builds a {@link FreeFormPreview}; not thread-safe, use once. */
    @ApiStatus.Experimental
    public static final class Builder<S> {
        private CellRule<S> cells = (level, multiblock, cell) -> true;
        private HelpRule<S> helps = (multiblock, held) -> multiblock.members().size() < multiblock.limit()
                && multiblock.size() < multiblock.type().ceiling();
        private NeedRule<S> needs = FreeFormPreview::standardNeeds;

        private Builder() {
        }

        /** Which free cells are shown, beyond being free and touching no other multiblock. */
        public Builder<S> cells(CellRule<S> rule) {
            this.cells = Objects.requireNonNull(rule, "rule");
            return this;
        }

        /** Whether one more block helps. */
        public Builder<S> helps(HelpRule<S> rule) {
            this.helps = Objects.requireNonNull(rule, "rule");
            return this;
        }

        /** The lines; call {@link FreeFormPreview#standardNeeds(Multiblock, Sink)} to keep the standard ones too. */
        public Builder<S> needs(NeedRule<S> rule) {
            this.needs = Objects.requireNonNull(rule, "rule");
            return this;
        }

        /** The preview. */
        public FreeFormPreview<S> build() {
            return new FreeFormPreview<>(this);
        }
    }
}
