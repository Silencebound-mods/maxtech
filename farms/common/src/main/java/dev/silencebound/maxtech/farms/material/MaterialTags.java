package dev.silencebound.maxtech.farms.material;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/** The {@code c:} tags of Farms' materials ({@code c:ingots/zinc}, {@code c:ores/void_salt}, ...). */
public final class MaterialTags {
    private MaterialTags() {
    }

    /** The block tag {@code c:<group>/<material>}. */
    public static TagKey<Block> block(String group, FarmsOre material) {
        return TagKey.create(Registries.BLOCK, common(group, material));
    }

    /** The item tag {@code c:<group>/<material>}. */
    public static TagKey<Item> item(String group, FarmsOre material) {
        return TagKey.create(Registries.ITEM, common(group, material));
    }

    private static ResourceLocation common(String group, FarmsOre material) {
        return ResourceLocation.fromNamespaceAndPath("c", group + "/" + material.id());
    }
}
