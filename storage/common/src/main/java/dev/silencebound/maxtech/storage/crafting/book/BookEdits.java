package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;

/** Copies of a recipe with one setting changed, for the tab's edits. Pure; any thread. */
final class BookEdits {
    private BookEdits() {
    }

    static Recipe withEnabled(Recipe recipe, boolean enabled) {
        return new Recipe(recipe.id(), recipe.mode(), recipe.inputs(), recipe.picked(), recipe.outputs(),
                recipe.recipeType(), recipe.recipe(), recipe.worker(), recipe.priority(), enabled, recipe.source(),
                recipe.substitutes(), recipe.overrides());
    }

    static Recipe withPriority(Recipe recipe, int priority) {
        return new Recipe(recipe.id(), recipe.mode(), recipe.inputs(), recipe.picked(), recipe.outputs(),
                recipe.recipeType(), recipe.recipe(), recipe.worker(), priority, recipe.enabled(), recipe.source(),
                recipe.substitutes(), recipe.overrides());
    }
}
