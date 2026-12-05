package dev.silencebound.maxtech.farms.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchOptionType;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import org.jspecify.annotations.Nullable;

/**
 * The option of a bench cell (Farms PRD 6: the experiment bench gates the big unlocks): the items an experiment uses
 * up, an optional specimen it uses up, the ticks it takes and the MU and medium it draws from the lab hub over its run.
 * JSON: {@code {"type": "experiment", "inputs": [{"item": "#c:ingots/iron", "count": 16}], "ticks": 1200, "mu": 20000,
 * "medium": 2000, "specimen": {"class": 2, "generation": 3}}}; {@code mu}, {@code medium} and {@code specimen} may be
 * left out. The experiment bench runs it for its owner's team. Immutable; any thread.
 *
 * @param inputs
 *            what the experiment uses up, at least one and at most {@link ResearchEntry#MAX_LIST}
 * @param ticks
 *            how long it runs, at least 1
 * @param mu
 *            MU it draws over its run, 0 for none
 * @param medium
 *            mB of medium it draws from the hub's tank over its run, any tier; 0 for none
 * @param specimen
 *            the specimen it uses up, or empty when it needs none
 */
public record ExperimentOption(List<Input> inputs, int ticks, long mu, long medium,
        Optional<SpecimenNeed> specimen) implements ResearchOption {
    /** The fields of an experiment option. */
    public static final MapCodec<ExperimentOption> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(ExtraCodecs.nonEmptyList(Input.CODEC.sizeLimitedListOf(ResearchEntry.MAX_LIST)).fieldOf("inputs")
                    .forGetter(ExperimentOption::inputs),
                    Codec.intRange(1, Integer.MAX_VALUE).fieldOf("ticks").forGetter(ExperimentOption::ticks),
                    notNegative("MU").optionalFieldOf("mu", 0L).forGetter(ExperimentOption::mu),
                    notNegative("Medium").optionalFieldOf("medium", 0L).forGetter(ExperimentOption::medium),
                    SpecimenNeed.CODEC.optionalFieldOf("specimen").forGetter(ExperimentOption::specimen))
            .apply(instance, ExperimentOption::new));
    /** The type, written as {@code experiment}. */
    public static final ResearchOptionType<ExperimentOption> TYPE = new ResearchOptionType<>("experiment", CODEC);

    /** Copies the inputs, so the option stays immutable. */
    public ExperimentOption {
        inputs = List.copyOf(inputs);
    }

    /** An experiment that draws no medium and needs no specimen. */
    public ExperimentOption(List<Input> inputs, int ticks, long mu) {
        this(inputs, ticks, mu, 0, Optional.empty());
    }

    /**
     * This option with its input counts, MU and medium times {@code scale} ({@code research.costMultiplier}), rounded
     * up; a count, MU or medium above 0 stays at least 1, 0 stays 0. The time and the specimen stay as they are.
     */
    public ExperimentOption scaled(double scale) {
        if (scale == 1.0) {
            return this;
        }
        Input[] scaledInputs = new Input[inputs.size()];
        for (int i = 0; i < scaledInputs.length; i++) {
            Input input = inputs.get(i);
            scaledInputs[i] = new Input(input.item(),
                    (int) Math.min(Integer.MAX_VALUE, MilestoneOption.scaled(input.count(), scale)));
        }
        return new ExperimentOption(List.of(scaledInputs), ticks, scaledAmount(mu, scale), scaledAmount(medium, scale),
                specimen);
    }

    private static long scaledAmount(long base, double scale) {
        return base <= 0 ? 0 : MilestoneOption.scaled(base, scale);
    }

    private static Codec<Long> notNegative(String what) {
        return Codec.LONG.validate(value -> value >= 0
                ? DataResult.success(value)
                : DataResult.error(() -> what + " must not be negative: " + value));
    }

    @Override
    public ResearchOptionType<?> type() {
        return TYPE;
    }

    /**
     * The specimen an experiment uses up: of at least danger class {@code dangerClass} (any class for 0) and at least
     * generation {@code generation}. JSON: {@code {"class": 2, "generation": 3}}, both optional. A class needs a mob
     * specimen, since only mobs have one.
     *
     * @param dangerClass
     *            the lowest class, 1 (I) to 5 (V), or 0 for any
     * @param generation
     *            the lowest generation, 1 to {@link Specimen#MAX_GENERATION}
     */
    public record SpecimenNeed(int dangerClass, int generation) {
        static final Codec<SpecimenNeed> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, DangerClass.V.level()).optionalFieldOf("class", 0)
                        .forGetter(SpecimenNeed::dangerClass),
                Codec.intRange(1, Specimen.MAX_GENERATION).optionalFieldOf("generation", 1)
                        .forGetter(SpecimenNeed::generation))
                .apply(instance, SpecimenNeed::new));

        /** Whether {@code specimen}, of danger class {@code danger} (null for none), fits. */
        public boolean fits(Specimen specimen, @Nullable DangerClass danger) {
            if (specimen.generation() < generation) {
                return false;
            }
            return dangerClass == 0 || (danger != null && danger.level() >= dangerClass);
        }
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
