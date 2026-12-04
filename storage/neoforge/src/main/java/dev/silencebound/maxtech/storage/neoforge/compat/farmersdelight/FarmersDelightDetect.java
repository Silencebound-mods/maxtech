package dev.silencebound.maxtech.storage.neoforge.compat.farmersdelight;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jspecify.annotations.Nullable;
import vectorwing.farmersdelight.common.crafting.CookingPotRecipe;
import vectorwing.farmersdelight.common.crafting.CuttingBoardRecipe;
import vectorwing.farmersdelight.common.crafting.ingredient.ChanceResult;

/**
 * Auto-detection for Farmer's Delight's cooking pot and cutting board. A cooking pot recipe reads as its ingredients
 * plus one serving container (the bowl) per meal; the heat under the pot is the player's setup. A cutting board recipe
 * reads as its input and all its results, chance results with their chance; the knife or axe is no input, since whoever
 * cuts (a player or a deployer) holds it. Load only with Farmer's Delight.
 */
public final class FarmersDelightDetect {
    /** Farmer's Delight's mod id. */
    public static final String MOD_ID = "farmersdelight";
    static final ResourceLocation COOKING = ResourceLocation.fromNamespaceAndPath(MOD_ID, "cooking");
    static final ResourceLocation CUTTING = ResourceLocation.fromNamespaceAndPath(MOD_ID, "cutting");

    private FarmersDelightDetect() {
    }

    /** Registers the blocks and readers; called once during mod construction with Farmer's Delight loaded. */
    public static void register() {
        WorkerRecipeTypes.register(ResourceLocation.fromNamespaceAndPath(MOD_ID, "cooking_pot"), COOKING);
        WorkerRecipeTypes.register(ResourceLocation.fromNamespaceAndPath(MOD_ID, "cutting_board"), CUTTING);
        RecipeReader reader = RecipeReader.of(FarmersDelightDetect::read);
        WorkerRecipeTypes.reader(COOKING, reader);
        WorkerRecipeTypes.reader(CUTTING, reader);
    }

    /** One cooking pot or cutting board recipe; null for any other. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        DetectBuilder builder = new DetectBuilder();
        ResourceLocation type;
        switch (holder.value()) {
            case CookingPotRecipe recipe -> {
                for (Ingredient ingredient : recipe.getIngredients()) {
                    builder.item(ingredient, 1);
                }
                ItemStack meal = recipe.getResultItem(level.registryAccess());
                ItemStack container = recipe.getOutputContainer();
                if (!container.isEmpty()) {
                    builder.item(container, (long) container.getCount() * meal.getCount());
                }
                builder.output(meal);
                type = COOKING;
            }
            case CuttingBoardRecipe recipe -> {
                for (Ingredient ingredient : recipe.getIngredients()) {
                    builder.item(ingredient, 1);
                }
                for (ChanceResult result : recipe.getRollableResults()) {
                    builder.output(result.stack(), result.chance());
                }
                type = CUTTING;
            }
            default -> {
                return null;
            }
        }
        return builder.build(holder.id(), type, Recipe.Mode.PROCESSING);
    }
}
