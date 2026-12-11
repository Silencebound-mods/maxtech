package dev.silencebound.maxtech.farms.breeding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

/** The breeding rules of Farms PRD 7.1 with seeded randoms: generation, values, trait chances and the trait limit. */
class BreedingTest {
    private static final Breeding.Chances DEFAULTS = new Breeding.Chances(30, 90, 45, 2);
    private static final ResourceLocation PHOSPHORITE = ResourceLocation.fromNamespaceAndPath("maxtech_farms",
            "phosphorite");
    private static final int RUNS = 20_000;

    @Test
    void sameKindAndTargetOnly() {
        Specimen a = Specimen.fresh(SpecimenKind.MINERAL, PHOSPHORITE);
        assertTrue(Breeding.canBreed(a, new Specimen(SpecimenKind.MINERAL, PHOSPHORITE, 5, 3, 3, 3, Set.of())));
        assertFalse(Breeding.canBreed(a, Specimen.fresh(SpecimenKind.MINERAL,
                ResourceLocation.fromNamespaceAndPath("maxtech_farms", "cinderite"))));
        assertFalse(Breeding.canBreed(a, Specimen.fresh(SpecimenKind.MOB, PHOSPHORITE)));
    }

    @Test
    void generationIsHigherParentPlusOne() {
        assertEquals(4, Breeding.generation(3, 2, 10));
        assertEquals(4, Breeding.generation(2, 3, 10));
        assertEquals(2, Breeding.generation(1, 1, 10));
    }

    @Test
    void generationStopsAtTenAndAtTheCap() {
        assertEquals(10, Breeding.generation(9, 9, 10));
        assertEquals(10, Breeding.generation(10, 4, 10));
        assertEquals(10, Breeding.generation(10, 1, 12), "never above the maximum, whatever the cap");
        assertEquals(3, Breeding.generation(2, 1, 3), "tier I");
        assertEquals(3, Breeding.generation(3, 3, 3), "at the tier I cap");
        assertEquals(6, Breeding.generation(6, 5, 6), "at the tier II cap");
        assertEquals(5, Breeding.generation(5, 1, 3), "a parent above the cap keeps its generation");
    }

    @Test
    void valueIsAverageRoundedDownWithoutTheChance() {
        RandomSource random = RandomSource.create(1);
        assertEquals(4, Breeding.value(4, 5, 0, random));
        assertEquals(4, Breeding.value(5, 4, 0, random));
        assertEquals(1, Breeding.value(1, 2, 0, random));
        assertEquals(6, Breeding.value(6, 6, 0, random));
    }

    @Test
    void valueIsOneMoreAtTheChanceAndNeverAboveTen() {
        RandomSource random = RandomSource.create(1);
        assertEquals(5, Breeding.value(4, 5, 100, random));
        assertEquals(10, Breeding.value(10, 10, 100, random));
    }

    @Test
    void valueGoesUpAboutThirtyPercentOfTheTime() {
        for (long seed = 1; seed <= 5; seed++) {
            RandomSource random = RandomSource.create(seed);
            int up = 0;
            for (int i = 0; i < RUNS; i++) {
                int value = Breeding.value(3, 6, 30, random);
                assertTrue(value == 4 || value == 5, "average 4 or one more, got " + value);
                if (value == 5) {
                    up++;
                }
            }
            assertNear(0.30, up, "value +1 with seed " + seed);
        }
    }

    @Test
    void traitOfBothParentsAtNinetyPercent() {
        Set<SpecimenTrait> lucky = EnumSet.of(SpecimenTrait.LUCKY);
        RandomSource random = RandomSource.create(7);
        int kept = 0;
        for (int i = 0; i < RUNS; i++) {
            if (Breeding.traits(lucky, lucky, new Breeding.Chances(0, 90, 45, 0), random)
                    .contains(SpecimenTrait.LUCKY)) {
                kept++;
            }
        }
        assertNear(0.90, kept, "a trait both parents carry");
    }

    @Test
    void traitOfOneParentAtFortyFivePercent() {
        RandomSource random = RandomSource.create(11);
        int kept = 0;
        for (int i = 0; i < RUNS; i++) {
            if (Breeding.traits(EnumSet.of(SpecimenTrait.HARDY), Set.of(), new Breeding.Chances(0, 90, 45, 0), random)
                    .contains(SpecimenTrait.HARDY)) {
                kept++;
            }
        }
        assertNear(0.45, kept, "a trait one parent carries");
    }

    @Test
    void newTraitAtTwoPercentAndOnlyOneNeitherParentHas() {
        RandomSource random = RandomSource.create(13);
        Set<SpecimenTrait> lucky = EnumSet.of(SpecimenTrait.LUCKY);
        int fresh = 0;
        for (int i = 0; i < RUNS; i++) {
            Set<SpecimenTrait> traits = Breeding.traits(lucky, lucky, new Breeding.Chances(0, 0, 0, 2), random);
            assertFalse(traits.contains(SpecimenTrait.LUCKY), "the parents' trait is not the new one");
            assertTrue(traits.size() <= 1, "one new trait at most");
            fresh += traits.size();
        }
        assertNear(0.02, fresh, "a new trait");
    }

    @Test
    void noNewTraitWhenTheParentsHoldThemAll() {
        RandomSource random = RandomSource.create(17);
        for (int i = 0; i < 200; i++) {
            Set<SpecimenTrait> traits = Breeding.traits(EnumSet.of(SpecimenTrait.LUCKY, SpecimenTrait.FRUGAL),
                    EnumSet.of(SpecimenTrait.HARDY), new Breeding.Chances(0, 0, 0, 100), random);
            assertTrue(traits.isEmpty(), "every trait is held by a parent, got " + traits);
        }
    }

    @Test
    void atMostTwoTraitsSharedFirst() {
        // Lucky in both, Frugal and Hardy in one each: three candidates at 100 %, Lucky always stays.
        Breeding.Chances certain = new Breeding.Chances(0, 100, 100, 100);
        int frugal = 0;
        RandomSource random = RandomSource.create(19);
        for (int i = 0; i < 400; i++) {
            Set<SpecimenTrait> traits = Breeding.traits(EnumSet.of(SpecimenTrait.LUCKY, SpecimenTrait.FRUGAL),
                    EnumSet.of(SpecimenTrait.LUCKY, SpecimenTrait.HARDY), certain, random);
            assertEquals(Specimen.MAX_TRAITS, traits.size(), "at most two traits: " + traits);
            assertTrue(traits.contains(SpecimenTrait.LUCKY), "the shared trait first: " + traits);
            if (traits.contains(SpecimenTrait.FRUGAL)) {
                frugal++;
            }
        }
        assertTrue(frugal > 120 && frugal < 280, "the second trait picked at random, Frugal " + frugal + " of 400");
    }

    @Test
    void sharedTraitsPickedAtRandom() {
        // Every trait in both parents at 100 %: two of three stay, each about two thirds of the time.
        Set<SpecimenTrait> every = EnumSet.allOf(SpecimenTrait.class);
        Breeding.Chances certain = new Breeding.Chances(0, 100, 0, 0);
        Map<SpecimenTrait, Integer> kept = new EnumMap<>(SpecimenTrait.class);
        RandomSource random = RandomSource.create(23);
        for (int i = 0; i < 600; i++) {
            Set<SpecimenTrait> traits = Breeding.traits(every, every, certain, random);
            assertEquals(Specimen.MAX_TRAITS, traits.size(), "at most two traits: " + traits);
            for (SpecimenTrait trait : traits) {
                kept.merge(trait, 1, Integer::sum);
            }
        }
        for (SpecimenTrait trait : SpecimenTrait.values()) {
            int count = kept.getOrDefault(trait, 0);
            assertTrue(count > 300 && count < 500, trait + " kept " + count + " of 600");
        }
    }

    @Test
    void offspringTakesEveryRule() {
        Specimen a = new Specimen(SpecimenKind.MINERAL, PHOSPHORITE, 2, 4, 2, 6, EnumSet.of(SpecimenTrait.LUCKY));
        Specimen b = new Specimen(SpecimenKind.MINERAL, PHOSPHORITE, 3, 6, 5, 2, EnumSet.of(SpecimenTrait.LUCKY));
        Specimen child = Breeding.offspring(a, b, 10, new Breeding.Chances(0, 100, 0, 0), RandomSource.create(3));
        assertEquals(new Specimen(SpecimenKind.MINERAL, PHOSPHORITE, 4, 5, 3, 4, EnumSet.of(SpecimenTrait.LUCKY)),
                child);
        Specimen capped = Breeding.offspring(a, b, 3, DEFAULTS, RandomSource.create(3));
        assertEquals(3, capped.stability(), "the tier I cap");
    }

    private static void assertNear(double expected, int hits, String what) {
        double share = hits / (double) RUNS;
        assertTrue(Math.abs(share - expected) < 0.015, what + ": expected about " + expected + ", got " + share);
    }
}
