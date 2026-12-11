package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import java.util.ArrayList;
import java.util.List;

/**
 * What an offspring of two specimens can be, by the same rules as {@link Breeding}: the generation, each value as a
 * base and whether a +1 is possible, and the chance of each trait. What the Gene Bridge's screen shows; pure, any
 * thread.
 *
 * @param generation
 *            the offspring's generation
 * @param growth
 *            the Growth value: parents' average rounded down, and whether one more is possible
 * @param gain
 *            the Gain value, as {@code growth}
 * @param strength
 *            the Strength value, as {@code growth}
 * @param traits
 *            the traits with a chance above 0, in trait order
 */
public record BreedingPreview(int generation, Value growth, Value gain, Value strength, List<TraitChance> traits) {
    /** Where a trait's chance comes from. */
    public enum Source {
        /** Both parents carry it. */
        BOTH,
        /** One parent carries it. */
        ONE,
        /** Neither does; one of the traits no parent has is picked. */
        NEW
    }

    /**
     * A value of the offspring.
     *
     * @param base
     *            the parents' average rounded down
     * @param maybeUp
     *            whether a +1 is possible (chance above 0 and {@code base} below the maximum)
     */
    public record Value(int base, boolean maybeUp) {
    }

    /**
     * A trait's chance.
     *
     * @param trait
     *            the trait
     * @param tenths
     *            the chance in tenths of a percent (a new trait's chance is shared among the traits no parent has)
     * @param source
     *            where the chance comes from
     */
    public record TraitChance(SpecimenTrait trait, int tenths, Source source) {
    }

    /** The preview of {@code first} and {@code second} (which may breed) with the lab's generation {@code cap}. */
    public static BreedingPreview of(Specimen first, Specimen second, int cap, Breeding.Chances chances) {
        List<TraitChance> traits = new ArrayList<>();
        int unheld = 0;
        for (SpecimenTrait trait : SpecimenTrait.values()) {
            boolean inFirst = first.traits().contains(trait);
            boolean inSecond = second.traits().contains(trait);
            if (inFirst && inSecond) {
                add(traits, trait, chances.bothPercent() * 10, Source.BOTH);
            } else if (inFirst || inSecond) {
                add(traits, trait, chances.onePercent() * 10, Source.ONE);
            } else {
                unheld++;
            }
        }
        if (unheld > 0) {
            int each = Math.min(chances.newPercent(), 100) * 10 / unheld;
            for (SpecimenTrait trait : SpecimenTrait.values()) {
                if (!first.traits().contains(trait) && !second.traits().contains(trait)) {
                    add(traits, trait, each, Source.NEW);
                }
            }
        }
        int up = chances.valueUpPercent();
        return new BreedingPreview(Breeding.generation(first.stability(), second.stability(), cap),
                value(first.growth(), second.growth(), up), value(first.gain(), second.gain(), up),
                value(first.strength(), second.strength(), up), List.copyOf(traits));
    }

    private static Value value(int first, int second, int upPercent) {
        int base = (first + second) / 2;
        return new Value(Math.min(base, Specimen.MAX_VALUE), upPercent > 0 && base < Specimen.MAX_VALUE);
    }

    private static void add(List<TraitChance> traits, SpecimenTrait trait, int tenths, Source source) {
        if (tenths > 0) {
            traits.add(new TraitChance(trait, Math.min(tenths, 1000), source));
        }
    }
}
