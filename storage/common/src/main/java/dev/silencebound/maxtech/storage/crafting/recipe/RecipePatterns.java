package dev.silencebound.maxtech.storage.crafting.recipe;

import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternTable;
import java.util.Optional;

/** The pattern a book recipe runs as, for jobs and workers. Pure; any thread. */
public final class RecipePatterns {
    private RecipePatterns() {
    }

    /** The pattern {@code recipe} runs as; a recipe of a Crafter table names its table's recipe type. */
    public static CraftingPattern of(Recipe recipe) {
        return switch (recipe.mode()) {
            case PROCESSING -> new CraftingPattern(CraftingPattern.Kind.PROCESSING, recipe.inputs(), recipe.outputs(),
                    recipe.recipeType(), recipe.recipe());
            case CRAFTING -> new CraftingPattern(CraftingPattern.Kind.CRAFTING, recipe.inputs(), recipe.outputs(),
                    Optional.of(PatternTable.CRAFTING.recipeType()), recipe.recipe());
            case SMITHING -> new CraftingPattern(CraftingPattern.Kind.CRAFTING, recipe.inputs(), recipe.outputs(),
                    Optional.of(PatternTable.SMITHING.recipeType()), recipe.recipe());
            case STONECUTTING -> new CraftingPattern(CraftingPattern.Kind.CRAFTING, recipe.inputs(), recipe.outputs(),
                    Optional.of(PatternTable.STONECUTTING.recipeType()), recipe.recipe());
        };
    }
}
