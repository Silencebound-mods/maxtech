package dev.silencebound.maxtech.lib.api.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.jetbrains.annotations.ApiStatus;

/**
 * The built-in option every tree reads: spend {@code cost} research points, before the tree's scale applies
 * ({@link Research#cost}). JSON: {@code {"type": "points", "cost": 150}}. Completed with {@link Research#spendPoints}.
 * Immutable; any thread.
 *
 * @param cost
 *            the unscaled cost, above 0
 */
@ApiStatus.Experimental
public record PointsOption(long cost) implements ResearchOption {
    /** The fields of a points option. */
    public static final MapCodec<PointsOption> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(Codec.LONG
            .validate(cost -> cost > 0
                    ? DataResult.success(cost)
                    : DataResult.error(() -> "A point cost must be above 0"))
            .fieldOf("cost").forGetter(PointsOption::cost)).apply(instance, PointsOption::new));
    /** The type every tree has under the name {@code points}. */
    public static final ResearchOptionType<PointsOption> TYPE = new ResearchOptionType<>("points", CODEC);

    @Override
    public ResearchOptionType<?> type() {
        return TYPE;
    }
}
