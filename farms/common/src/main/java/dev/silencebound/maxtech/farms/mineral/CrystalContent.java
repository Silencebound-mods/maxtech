package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * The cultured crystals (FM4 item 9, owner 2026-12-07): what a crystal seed grows into in a mineral vat, one per medium
 * tier: dull on basic, clear on enriched, radiant on advanced. What they are used for comes later. They stay on in
 * every material mode; their tags are {@code c:gems/<name>}.
 */
public final class CrystalContent {
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);

    public static final RegistryEntry<Item, Item> DULL_CRYSTAL = crystal("dull_crystal");
    public static final RegistryEntry<Item, Item> CLEAR_CRYSTAL = crystal("clear_crystal");
    public static final RegistryEntry<Item, Item> RADIANT_CRYSTAL = crystal("radiant_crystal");

    private CrystalContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    private static RegistryEntry<Item, Item> crystal(String name) {
        return ITEMS.register(name, (ResourceLocation id) -> new Item(new Item.Properties()));
    }

    /** The crystal {@code tier} grows. */
    public static RegistryEntry<Item, Item> of(MediumTier tier) {
        return switch (tier) {
            case BASIC -> DULL_CRYSTAL;
            case ENRICHED -> CLEAR_CRYSTAL;
            case ADVANCED -> RADIANT_CRYSTAL;
        };
    }

    /** The three crystals, dull first. */
    public static List<RegistryEntry<Item, Item>> items() {
        return List.of(DULL_CRYSTAL, CLEAR_CRYSTAL, RADIANT_CRYSTAL);
    }

    /** The crystal's {@code c:gems/<name>} tag. */
    public static TagKey<Item> tag(MediumTier tier) {
        return TagKey.create(Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath("c", "gems/" + of(tier).id().getPath()));
    }
}
