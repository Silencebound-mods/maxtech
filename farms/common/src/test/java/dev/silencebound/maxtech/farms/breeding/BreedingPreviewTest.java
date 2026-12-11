package dev.silencebound.maxtech.farms.breeding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import java.util.EnumSet;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** What the Gene Bridge's screen previews: the mockup's cow pair and the edges of the rules. */
class BreedingPreviewTest {
    private static final Breeding.Chances DEFAULTS = new Breeding.Chances(30, 90, 45, 2);
    private static final ResourceLocation COW = ResourceLocation.fromNamespaceAndPath("minecraft", "cow");

    private static Specimen cow(int gen, int growth, int gain, int strength, SpecimenTrait... traits) {
        EnumSet<SpecimenTrait> set = EnumSet.noneOf(SpecimenTrait.class);
        for (SpecimenTrait trait : traits) {
            set.add(trait);
        }
        return new Specimen(SpecimenKind.ANIMAL, COW, gen, growth, gain, strength, set);
    }

    @Test
    void mockupPair() {
        BreedingPreview preview = BreedingPreview.of(cow(3, 6, 4, 7, SpecimenTrait.LUCKY),
                cow(4, 5, 6, 7, SpecimenTrait.LUCKY, SpecimenTrait.HARDY), 6, DEFAULTS);
        assertEquals(5, preview.generation());
        assertEquals(new BreedingPreview.Value(5, true), preview.growth());
        assertEquals(new BreedingPreview.Value(5, true), preview.gain());
        assertEquals(new BreedingPreview.Value(7, true), preview.strength());
        assertEquals(3, preview.traits().size());
        assertEquals(new BreedingPreview.TraitChance(SpecimenTrait.LUCKY, 900, BreedingPreview.Source.BOTH),
                preview.traits().get(0));
        assertEquals(new BreedingPreview.TraitChance(SpecimenTrait.HARDY, 450, BreedingPreview.Source.ONE),
                preview.traits().get(1));
        assertEquals(new BreedingPreview.TraitChance(SpecimenTrait.FRUGAL, 20, BreedingPreview.Source.NEW),
                preview.traits().get(2));
    }

    @Test
    void capHoldsGenerationAndTenIsNoMaybe() {
        BreedingPreview preview = BreedingPreview.of(cow(4, 10, 10, 9), cow(4, 10, 10, 10), 3, DEFAULTS);
        assertEquals(4, preview.generation());
        assertFalse(preview.growth().maybeUp());
        assertEquals(10, preview.gain().base());
        assertEquals(9, preview.strength().base());
        assertTrue(preview.strength().maybeUp());
    }

    @Test
    void zeroChancesShowNothingExtra() {
        BreedingPreview preview = BreedingPreview.of(cow(1, 3, 3, 3, SpecimenTrait.LUCKY), cow(1, 4, 4, 4), 10,
                new Breeding.Chances(0, 90, 0, 0));
        assertFalse(preview.growth().maybeUp());
        assertEquals(3, preview.growth().base());
        assertTrue(preview.traits().isEmpty());
    }

    @Test
    void newChanceIsSharedAmongUnheldTraits() {
        BreedingPreview preview = BreedingPreview.of(cow(1, 3, 3, 3), cow(1, 3, 3, 3), 10,
                new Breeding.Chances(30, 90, 45, 6));
        assertEquals(3, preview.traits().size());
        for (BreedingPreview.TraitChance chance : preview.traits()) {
            assertEquals(20, chance.tenths());
        }
    }
}
