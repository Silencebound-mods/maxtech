package dev.silencebound.maxtech.farms.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchOptionType;

/**
 * The option of an entry that opens a row of the grid (Farms PRD 6: rows open by milestones): a number of successful
 * cycles and a number of different mobs cultured in the entry's tab. JSON:
 * {@code {"type": "milestone", "cycles": 200, "mobs": 4}}. Nothing counts towards it yet, so only the grant command
 * completes such an entry. Immutable; any thread.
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

    @Override
    public ResearchOptionType<?> type() {
        return TYPE;
    }
}
