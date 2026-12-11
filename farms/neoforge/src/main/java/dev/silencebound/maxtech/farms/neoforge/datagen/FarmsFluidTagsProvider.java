package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.AnimalContent;
import net.neoforged.neoforge.common.Tags;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.nutrient.NutrientTags;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.FluidTagsProvider;

/**
 * The nutrient media tag (the still fluid of every medium tier), the nucleotide gel tag and Farms' honey in
 * {@code c:honey}.
 */
final class FarmsFluidTagsProvider extends FluidTagsProvider {
    FarmsFluidTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries, MaxtechFarms.MOD_ID, null);
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        tag(NutrientTags.MEDIA).add(NutrientFluids.BASIC_SOURCE.get(), NutrientFluids.ENRICHED_SOURCE.get(),
                NutrientFluids.ADVANCED_SOURCE.get());
        tag(NutrientTags.GEL).add(NutrientFluids.GEL_SOURCE.get());
        tag(Tags.Fluids.HONEY).add(AnimalContent.HONEY.get());
    }
}
