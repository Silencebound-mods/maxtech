package dev.silencebound.maxtech.storage.crafting.library;

import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Recipe memory of one of {@link #TIERS} tiers: a library shelf holds it, and each one adds its tier's recipes
 * ({@code crafting.recipeLibrary.tier<N>Recipes}) to its library's Recipe Book. Stacks to 1, since a shelf slot holds
 * one.
 */
public final class RecipeMemoryItem extends Item {
    /** How many tiers there are; tiers are 1 to this. */
    public static final int TIERS = 4;

    private final int tier;

    public RecipeMemoryItem(int tier, Properties properties) {
        super(properties.stacksTo(1));
        if (tier < 1 || tier > TIERS) {
            throw new IllegalArgumentException("recipe memory tier " + tier);
        }
        this.tier = tier;
    }

    /** The tier, 1 to {@link #TIERS}. */
    public int tier() {
        return tier;
    }

    /** Recipes one memory of {@code tier} adds, from the server config. */
    public static int recipes(int tier) {
        return switch (tier) {
            case 1 -> StorageServerConfig.RECIPE_MEMORY_TIER_1.getAsInt();
            case 2 -> StorageServerConfig.RECIPE_MEMORY_TIER_2.getAsInt();
            case 3 -> StorageServerConfig.RECIPE_MEMORY_TIER_3.getAsInt();
            case 4 -> StorageServerConfig.RECIPE_MEMORY_TIER_4.getAsInt();
            default -> 0;
        };
    }

    /** The tier of {@code stack}, or 0 when it is no recipe memory. */
    public static int tierOf(ItemStack stack) {
        return stack.getItem() instanceof RecipeMemoryItem memory ? memory.tier : 0;
    }
}
