package dev.silencebound.maxtech.farms.nutrient;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

/** Fluid tags of the nutrient media and of nucleotide gel. */
public final class NutrientTags {
    /**
     * Every nutrient medium: what the lab hub's tank, the mixer's output tank and the canisters take. Later medium
     * tiers join it.
     */
    public static final TagKey<Fluid> MEDIA = TagKey.create(Registries.FLUID, MaxtechFarms.id("nutrient_media"));

    /**
     * Nucleotide gel: what the Gene Bridge uses. The mixer's output tank and the canisters take it besides the media;
     * the lab hub's tank does not.
     */
    public static final TagKey<Fluid> GEL = TagKey.create(Registries.FLUID, MaxtechFarms.id("nucleotide_gel"));

    private NutrientTags() {
    }
}
