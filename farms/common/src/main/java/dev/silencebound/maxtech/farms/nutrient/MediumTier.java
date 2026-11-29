package dev.silencebound.maxtech.farms.nutrient;

import java.util.Optional;
import net.minecraft.world.level.material.Fluid;

/**
 * The tier of a nutrient medium (PRD §8). The tier sets the highest danger class a vat can culture; the classes
 * themselves are enforced where the roll is made, this enum only names the tier a medium belongs to. Basic is made of
 * Overworld ingredients, enriched of Nether ones and advanced of End ones.
 */
public enum MediumTier {
    /** Water and bone meal. */
    BASIC,
    /** Water and a Nether ingredient (magma cream or nether wart). */
    ENRICHED,
    /** Water and an End ingredient (chorus fruit). */
    ADVANCED;

    /** The tier of {@code fluid} (still or flowing), or empty for a fluid that is not a nutrient medium. */
    public static Optional<MediumTier> of(Fluid fluid) {
        for (MediumTier tier : values()) {
            NutrientFluids.Medium medium = NutrientFluids.of(tier);
            if (fluid.equals(medium.source().get()) || fluid.equals(medium.flowing().get())) {
                return Optional.of(tier);
            }
        }
        return Optional.empty();
    }
}
