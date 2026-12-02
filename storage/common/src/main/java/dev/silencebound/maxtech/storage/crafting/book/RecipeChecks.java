package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterGrid;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.pattern.TableRecipes;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipePatterns;
import java.util.Arrays;
import java.util.Optional;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * What the recipe editor's Save may put into the book, checked on the client for Save's tooltip and again on the server
 * for the payload: ranges (inputs, amounts, priority) and, for a Crafter table, that a Crafter would craft it: the game
 * recipe takes the picked keys laid out as the Crafter lays them and gives exactly the main output. Pure apart from
 * recipe lookups in the given level.
 */
public final class RecipeChecks {
    private RecipeChecks() {
    }

    /** Why the book refuses {@code recipe} from the editor, or null when it takes it. */
    public static RecipeDraft.@Nullable Problem problem(Level level, Recipe recipe) {
        RecipeDraft.Problem ranges = ranges(recipe);
        if (ranges != null) {
            return ranges;
        }
        if (recipe.mode() == Recipe.Mode.PROCESSING) {
            return null;
        }
        return crafts(level, recipe) ? null : RecipeDraft.Problem.NO_RECIPE;
    }

    /** Why {@code recipe}'s counts, amounts or priority are out of the editor's ranges, or null when they fit. */
    public static RecipeDraft.@Nullable Problem ranges(Recipe recipe) {
        if (recipe.inputs().size() > RecipeDraft.MAX_INPUTS) {
            return RecipeDraft.Problem.TOO_MANY_INPUTS;
        }
        if (recipe.outputs().size() > RecipeDraft.MAX_OUTPUTS || recipe.priority() < BookList.MIN_PRIORITY
                || recipe.priority() > BookList.MAX_PRIORITY) {
            return RecipeDraft.Problem.INVALID;
        }
        for (PatternInput input : recipe.inputs()) {
            if (input.amount() > PatternCodecs.MAX_AMOUNT) {
                return RecipeDraft.Problem.INVALID;
            }
        }
        for (PatternOutput output : recipe.outputs()) {
            if (output.amount() > PatternCodecs.MAX_AMOUNT) {
                return RecipeDraft.Problem.INVALID;
            }
        }
        return null;
    }

    /** Whether a Crafter crafts {@code recipe}'s main output from its picked keys in {@code level}. */
    static boolean crafts(Level level, Recipe recipe) {
        CraftingPattern pattern = RecipePatterns.of(recipe);
        StoredKey<?>[] keys = recipe.picked().toArray(new StoredKey<?>[0]);
        for (PatternInput input : recipe.inputs()) {
            if (input.amount() != 1) {
                return false;
            }
        }
        return switch (recipe.mode()) {
            case STONECUTTING -> TableRecipes.stonecutting(level, pattern, keys) != null;
            case SMITHING -> TableRecipes.smithing(level, pattern, keys) != null;
            case CRAFTING -> crafting(level, pattern, keys);
            case PROCESSING -> true;
        };
    }

    private static boolean crafting(Level level, CraftingPattern pattern, StoredKey<?>[] keys) {
        CraftingRecipe named = null;
        if (pattern.recipe().isPresent()) {
            Optional<RecipeHolder<?>> holder = level.getRecipeManager().byKey(pattern.recipe().get());
            named = holder.isPresent() && holder.get().value() instanceof CraftingRecipe crafting ? crafting : null;
        }
        for (CrafterGrid.Layout layout : CrafterGrid.layouts(named, pattern, keys)) {
            CraftingInput input = CraftingInput
                    .ofPositioned(layout.width(), layout.height(), Arrays.asList(layout.cells())).input();
            CraftingRecipe matched = named != null && named.matches(input, level)
                    ? named
                    : named == null
                            ? level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                                    .map(RecipeHolder::value).orElse(null)
                            : null;
            if (matched != null && TableRecipes.gives(pattern, matched.assemble(input, level.registryAccess()))) {
                return true;
            }
        }
        return false;
    }
}
