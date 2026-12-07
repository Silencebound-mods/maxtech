package dev.silencebound.maxtech.farms.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchOptionType;

/**
 * The option of an entry that opens a row of the grid (Farms PRD 6: rows open by milestones): a number of successful
 * cycles and a number of different kinds cultured in the entry's tab (mobs; on the Minerals tab minerals, the field
 * keeps its name {@code mobs}). JSON: {@code {"type": "milestone", "cycles": 200, "mobs": 4}}. Running vats count
 * towards it ({@link TabCounters}), which completes the entry once both are reached; the grant command completes it
 * too. Both targets scale with {@code research.costMultiplier}. Immutable; any thread.
 *
 * @param cycles
 *            successful cycles the team must have run, at least 1
 * @param mobs
 *            different mobs the team must have cultured, at least 1
 */
public record MilestoneOption(long cycles, int mobs) implements ResearchOption {
    /** The fields of a milestone option. */
    public static final MapCodec<MilestoneOption> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(Codec.LONG.validate(MilestoneOption::positive).fieldOf("cycles").forGetter(MilestoneOption::cycles),
                    Codec.intRange(1, Integer.MAX_VALUE).fieldOf("mobs").forGetter(MilestoneOption::mobs))
            .apply(instance, MilestoneOption::new));
    /** The type, written as {@code milestone}. */
    public static final ResearchOptionType<MilestoneOption> TYPE = new ResearchOptionType<>("milestone", CODEC);

    private static DataResult<Long> positive(Long value) {
        return value > 0 ? DataResult.success(value) : DataResult.error(() -> "Must be above 0: " + value);
    }

    /**
     * Whether {@code cycles} successful cycles and {@code mobs} different mobs reach both targets, each scaled by
     * {@code scale} (rounded up, at least 1).
     */
    public boolean met(long cycles, int mobs, double scale) {
        return cycles >= scaled(this.cycles, scale) && mobs >= scaled(this.mobs, scale);
    }

    /** The cycles needed at cost multiplier {@code scale}. */
    public long cyclesTarget(double scale) {
        return scaled(cycles, scale);
    }

    /** The different mobs needed at cost multiplier {@code scale}. */
    public long mobsTarget(double scale) {
        return scaled(mobs, scale);
    }

    /** {@code base} times {@code scale}, rounded up and at least 1; the rounding of Lib's counter targets. */
    static long scaled(long base, double scale) {
        double value = Math.ceil(base * scale);
        return value >= Long.MAX_VALUE ? Long.MAX_VALUE : Math.max(1L, (long) value);
    }

    @Override
    public ResearchOptionType<?> type() {
        return TYPE;
    }
}
