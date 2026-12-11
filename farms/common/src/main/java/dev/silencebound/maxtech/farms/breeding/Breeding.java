package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.util.RandomSource;

/**
 * The breeding rules of Farms PRD 7.1: what an offspring of two parents of the same target gets. Its generation (the
 * specimen's stability) is the higher parent's plus one, at most {@link Specimen#MAX_STABILITY} and the lab tier's cap,
 * and never below the higher parent's (inheritance only goes up, so a parent above the cap gives an offspring of its
 * own generation). Each value is the parents' average rounded down, with a chance of one more. A trait both parents
 * carry is inherited at one chance, a trait one parent carries at another, and a trait neither carries appears at a
 * small chance; past {@link Specimen#MAX_TRAITS} the shared traits stay first and the rest are picked at random (owner
 * 2026-12-11, open choice 16a). The chances come from the config ({@link Chances}). Pure; any thread, with a random the
 * caller owns.
 */
public final class Breeding {
    private static final SpecimenTrait[] TRAITS = SpecimenTrait.values();

    private Breeding() {
    }

    /**
     * The chances of one breeding, each in percent: a value's +1, a trait both parents carry, a trait one parent
     * carries and a new trait.
     */
    public record Chances(int valueUpPercent, int bothPercent, int onePercent, int newPercent) {
    }

    /** Whether {@code first} and {@code second} may breed: the same kind and the same target. */
    public static boolean canBreed(Specimen first, Specimen second) {
        return first.kind() == second.kind() && first.target().equals(second.target());
    }

    /**
     * The offspring's generation: one above the higher of {@code first} and {@code second}, at most {@code cap} (the
     * lab tier's) and {@link Specimen#MAX_STABILITY}, and never below the higher parent's.
     */
    public static int generation(int first, int second, int cap) {
        int higher = Math.max(first, second);
        int limit = Math.min(cap, Specimen.MAX_STABILITY);
        return higher < limit ? higher + 1 : higher;
    }

    /** One value of the offspring: the parents' average rounded down, {@code upPercent} % of the time one more. */
    public static int value(int first, int second, int upPercent, RandomSource random) {
        int average = (first + second) / 2;
        int value = roll(random, upPercent) ? average + 1 : average;
        return Math.min(value, Specimen.MAX_VALUE);
    }

    /**
     * The offspring's traits from {@code first}'s and {@code second}'s: each inherited or not by its chance, perhaps
     * one new one, and at most {@link Specimen#MAX_TRAITS}: shared traits first, each group picked at random.
     */
    public static Set<SpecimenTrait> traits(Set<SpecimenTrait> first, Set<SpecimenTrait> second, Chances chances,
            RandomSource random) {
        List<SpecimenTrait> shared = new ArrayList<>();
        List<SpecimenTrait> others = new ArrayList<>();
        List<SpecimenTrait> unheld = new ArrayList<>();
        for (SpecimenTrait trait : TRAITS) {
            boolean inFirst = first.contains(trait);
            boolean inSecond = second.contains(trait);
            if (inFirst && inSecond) {
                if (roll(random, chances.bothPercent())) {
                    shared.add(trait);
                }
            } else if (inFirst || inSecond) {
                if (roll(random, chances.onePercent())) {
                    others.add(trait);
                }
            } else {
                unheld.add(trait);
            }
        }
        if (roll(random, chances.newPercent()) && !unheld.isEmpty()) {
            others.add(unheld.get(random.nextInt(unheld.size())));
        }
        EnumSet<SpecimenTrait> result = EnumSet.noneOf(SpecimenTrait.class);
        while (result.size() < Specimen.MAX_TRAITS && !shared.isEmpty()) {
            result.add(shared.remove(random.nextInt(shared.size())));
        }
        while (result.size() < Specimen.MAX_TRAITS && !others.isEmpty()) {
            result.add(others.remove(random.nextInt(others.size())));
        }
        return result;
    }

    /**
     * The offspring of {@code first} and {@code second}, which {@link #canBreed}: their kind and target, the size and
     * colour {@code first} recorded, and generation, values and traits by the rules above with {@code cap} as the lab
     * tier's generation cap.
     */
    public static Specimen offspring(Specimen first, Specimen second, int cap, Chances chances, RandomSource random) {
        int generation = generation(first.stability(), second.stability(), cap);
        int growth = value(first.growth(), second.growth(), chances.valueUpPercent(), random);
        int gain = value(first.gain(), second.gain(), chances.valueUpPercent(), random);
        int strength = value(first.strength(), second.strength(), chances.valueUpPercent(), random);
        Set<SpecimenTrait> traits = traits(first.traits(), second.traits(), chances, random);
        return new Specimen(first.kind(), first.target(), generation, growth, gain, strength, traits, first.width(),
                first.height(), first.colour());
    }

    private static boolean roll(RandomSource random, int percent) {
        return percent > 0 && (percent >= 100 || random.nextInt(100) < percent);
    }
}
