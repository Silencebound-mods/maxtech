package dev.silencebound.maxtech.farms.specimen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/**
 * Which entity types the sampler's husbandry upgrade samples as animals: the {@code CREATURE} category and the water
 * creature categories (fish, axolotls, squid), plus {@link #ANIMALS}, minus {@link #NOT_ANIMALS}. Both tags win over
 * the category, the exclude tag over the include tag, so packs can move any mod's entity either way. Hostile mobs stay
 * mobs. Stateless; any thread that may read tags.
 */
public final class Animals {
    /** Entity types counted as animals besides the categories; pack makers add theirs here. */
    public static final TagKey<EntityType<?>> ANIMALS = TagKey.create(Registries.ENTITY_TYPE,
            MaxtechFarms.id("animals"));
    /** Entity types never counted as animals, whatever their category; wins over {@link #ANIMALS}. */
    public static final TagKey<EntityType<?>> NOT_ANIMALS = TagKey.create(Registries.ENTITY_TYPE,
            MaxtechFarms.id("not_animals"));

    private Animals() {
    }

    /** Whether {@code type} is an animal: not excluded, and either tagged or of an animal category. */
    public static boolean isAnimal(EntityType<?> type) {
        if (type.is(NOT_ANIMALS)) {
            return false;
        }
        return type.is(ANIMALS) || isAnimalCategory(type.getCategory());
    }

    /** Whether {@code category} is one of the animal categories: creatures and the three water creature ones. */
    public static boolean isAnimalCategory(MobCategory category) {
        return category == MobCategory.CREATURE || category == MobCategory.WATER_CREATURE
                || category == MobCategory.UNDERGROUND_WATER_CREATURE || category == MobCategory.WATER_AMBIENT;
    }
}
