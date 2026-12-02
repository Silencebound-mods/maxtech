package dev.silencebound.maxtech.storage.crafting.share;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.book.RecipeChecks;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The recipes one Recipe Data entry holds (batch D, commit 2): up to {@link #MAX_RECIPES} manual or recorded recipes,
 * copied with their ids, switches and priorities. The entries live in the world's saved data ({@link RecipeDataStore});
 * the item carries only the entry's id and a summary ({@link RecipeDataRef}). Refuses more than {@link #MAX_RECIPES}
 * recipes, an id held twice, another source and anything out of the editor's ranges ({@link RecipeChecks#ranges}).
 *
 * @param recipes
 *            the recipes in the book's order
 */
public record RecipeData(List<Recipe> recipes) {
    /** The most recipes one item holds: the top memory tier's (owner, batch D). */
    public static final int MAX_RECIPES = 2048;
    public static final RecipeData EMPTY = new RecipeData(List.of());

    public RecipeData {
        recipes = List.copyOf(recipes);
        String problem = problem(recipes);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
    }

    /** How many recipes it holds. */
    public int size() {
        return recipes.size();
    }

    /** Whether it holds none. */
    public boolean isEmpty() {
        return recipes.isEmpty();
    }

    /** What makes {@code recipes} no valid recipe data, or null when they are. */
    public static @Nullable String problem(List<Recipe> recipes) {
        if (recipes.size() > MAX_RECIPES) {
            return "Recipe data with " + recipes.size() + " recipes";
        }
        ObjectOpenHashSet<UUID> ids = new ObjectOpenHashSet<>(recipes.size());
        for (Recipe recipe : recipes) {
            if (!ids.add(recipe.id())) {
                return "Recipe " + recipe.id() + " twice";
            }
            if (!copied(recipe.source())) {
                return "Recipe " + recipe.id() + " is " + recipe.source();
            }
            if (RecipeChecks.ranges(recipe) != null) {
                return "Recipe " + recipe.id() + " out of range";
            }
        }
        return null;
    }

    /** Whether recipes of {@code source} are copied onto recipe data: manual and recorded ones (batch D answer 11). */
    public static boolean copied(Recipe.Source source) {
        return source == Recipe.Source.MANUAL || source == Recipe.Source.RECORDED;
    }
}
