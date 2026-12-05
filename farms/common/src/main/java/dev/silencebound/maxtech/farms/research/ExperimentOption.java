package dev.silencebound.maxtech.farms.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchOptionType;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

/**
 * The option of a bench cell (Farms PRD 6: the experiment bench gates the big unlocks): the items an experiment uses
 * up, the ticks it takes and the MU it draws in total. JSON:
 * {@code {"type": "experiment", "inputs": [{"item": "#c:ingots/iron", "count": 16}], "ticks": 1200, "mu": 20000}}. The
 * bench that runs experiments does not exist yet, so only the grant command completes such an entry. Immutable; any
 * thread.
 *
 * @param inputs
 *            what the experiment uses up, at least one and at most {@link ResearchEntry#MAX_LIST}
 * @param ticks
 *            how long it runs, at least 1
 * @param mu
 *            MU it draws over its run, 0 for none
 */
public record ExperimentOption(List<Input> inputs, int ticks, long mu) implements ResearchOption {
    /** The fields of an experiment option. */
    public static final MapCodec<ExperimentOption> CODEC = RecordCodecBuilder
            .mapCodec(instance -> instance
                    .group(ExtraCodecs
                            .nonEmptyList(Input.CODEC.sizeLimitedListOf(ResearchEntry.MAX_LIST)).fieldOf(
                                    "inputs")
                            .forGetter(ExperimentOption::inputs),
                            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("ticks").forGetter(ExperimentOption::ticks),
                            Codec.LONG
                                    .validate(mu -> mu >= 0
                                            ? DataResult.success(mu)
                                            : DataResult.error(() -> "MU must not be negative: " + mu))
                                    .optionalFieldOf("mu", 0L).forGetter(ExperimentOption::mu))
                    .apply(instance, ExperimentOption::new));
    /** The type, written as {@code experiment}. */
    public static final ResearchOptionType<ExperimentOption> TYPE = new ResearchOptionType<>("experiment", CODEC);

    /** Copies the inputs, so the option stays immutable. */
    public ExperimentOption {
        inputs = List.copyOf(inputs);
    }

    @Override
    public ResearchOptionType<?> type() {
        return TYPE;
    }

    /**
     * One input of an experiment.
     *
     * @param item
     *            an item id, or an item tag written with a leading {@code #}
     * @param count
     *            how many it uses up, at least 1
     */
    public record Input(ExtraCodecs.TagOrElementLocation item, int count) {
        static final Codec<Input> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(ExtraCodecs.TAG_OR_ELEMENT_ID.fieldOf("item").forGetter(Input::item),
                        Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("count", 1).forGetter(Input::count))
                .apply(instance, Input::new));

        /** {@code count} of the items in item tag {@code tag}. */
        public static Input ofTag(ResourceLocation tag, int count) {
            return new Input(new ExtraCodecs.TagOrElementLocation(tag, true), count);
        }
    }
}
