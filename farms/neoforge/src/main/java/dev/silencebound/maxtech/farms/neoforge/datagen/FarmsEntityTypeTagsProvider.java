package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.specimen.Animals;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.EntityTypeTagsProvider;
import net.minecraft.world.entity.EntityType;

/**
 * The animal tags: {@code maxtech_farms:animals} starts empty (the categories already count; packs add to it) and
 * {@code maxtech_farms:not_animals} lists the creature-category entities that are not animals.
 */
final class FarmsEntityTypeTagsProvider extends EntityTypeTagsProvider {
    FarmsEntityTypeTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries, MaxtechFarms.MOD_ID, null);
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        tag(Animals.ANIMALS);
        tag(Animals.NOT_ANIMALS).add(EntityType.WANDERING_TRADER, EntityType.ALLAY);
        StallData.entityTags(this::tag);
    }
}
