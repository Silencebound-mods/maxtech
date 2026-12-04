package dev.silencebound.maxtech.storage.neoforge.compat.emi;

import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.gui.transfer.CraftingGridMenu;
import dev.silencebound.maxtech.lib.gui.transfer.CraftingGridMenus;
import dev.silencebound.maxtech.storage.neoforge.compat.viewer.TerminalShortfall;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import dev.emi.emi.api.stack.TagEmiIngredient;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternFaces;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/**
 * Turns an EMI recipe into what Storage's transfers need: shortfall inputs for the terminal, crafting grid cells and
 * pattern transfers. EMI shows a recipe's inputs as ingredients (one stack, several, or a tag) and its outputs as
 * stacks; items and fluids are read from them, anything else is skipped. No screen or client state is touched, so the
 * conversion can be unit tested.
 */
final class EmiRecipeInputs {
    private EmiRecipeInputs() {
    }

    /** The key a stack stands for, one of it: an item or a fluid; null for an empty stack or any other kind. */
    static @Nullable StoredKey<?> key(EmiStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        Object key = stack.getKey();
        if (key instanceof Item item) {
            return StorageKeys.of(ItemKey.of(item, stack.getComponentChanges()));
        }
        if (key instanceof Fluid fluid) {
            return StorageKeys.of(FluidKey.of(fluid, stack.getComponentChanges()));
        }
        return null;
    }

    /** One shortfall input per recipe input; an ingredient with no item or fluid has no candidates. */
    static List<TerminalShortfall.Input> shortfallInputs(EmiRecipe recipe) {
        List<EmiIngredient> ingredients = recipe.getInputs();
        List<TerminalShortfall.Input> inputs = new ArrayList<>(ingredients.size());
        for (EmiIngredient ingredient : ingredients) {
            List<StoredKey<?>> candidates = new ArrayList<>();
            long need = 0;
            for (EmiStack stack : ingredient.getEmiStacks()) {
                StoredKey<?> key = key(stack);
                if (key != null) {
                    candidates.add(key);
                    need = Math.max(need, Math.max(stack.getAmount(), ingredient.getAmount()));
                }
            }
            inputs.add(new TerminalShortfall.Input(candidates, need));
        }
        return inputs;
    }

    /**
     * The nine cells of a crafting grid, row by row, each with the stacks acceptable there (empty cells empty). EMI
     * pads a shaped recipe's inputs to three columns, so the input index is the cell.
     */
    static List<List<ItemStack>> gridCells(EmiRecipe recipe) {
        List<EmiIngredient> inputs = recipe.getInputs();
        List<List<ItemStack>> cells = new ArrayList<>(CraftingGridMenu.GRID_SIZE);
        for (int cell = 0; cell < CraftingGridMenu.GRID_SIZE; cell++) {
            List<ItemStack> stacks = new ArrayList<>();
            if (cell < inputs.size()) {
                for (EmiStack stack : inputs.get(cell).getEmiStacks()) {
                    if (stacks.size() < CraftingGridMenus.MAX_CANDIDATES
                            && StorageKeys.inner(key(stack)) instanceof ItemKey item) {
                        stacks.add(item.toStack(1));
                    }
                }
            }
            cells.add(stacks);
        }
        return cells;
    }

    /**
     * Pattern entries of the first item or fluid of each ingredient, at most {@code limit}: its amount (the larger of
     * the stack's and the ingredient's), its chance, and the tag of a tag ingredient.
     */
    static List<PatternTransfer.Entry> patternEntries(List<? extends EmiIngredient> ingredients, int limit) {
        List<PatternTransfer.Entry> entries = new ArrayList<>();
        for (EmiIngredient ingredient : ingredients) {
            if (entries.size() >= limit) {
                break;
            }
            for (EmiStack stack : ingredient.getEmiStacks()) {
                StoredKey<?> key = key(stack);
                if (key != null) {
                    Optional<ResourceLocation> tag = ingredient instanceof TagEmiIngredient tagged
                            ? Optional.of(tagged.key.location())
                            : Optional.empty();
                    float chance = ingredient.getChance();
                    entries.add(new PatternTransfer.Entry(key, Math.max(stack.getAmount(), ingredient.getAmount()), tag,
                            chance > 0f && chance < 1f ? chance : 1f));
                    break;
                }
            }
        }
        return entries;
    }

    /**
     * The recipe type of an EMI recipe: its backing recipe's, else the one of the game recipe with its id in
     * {@code recipes} when there is one, JEI's brewing id on EMI's brewing page; else empty.
     */
    static Optional<ResourceLocation> recipeType(EmiRecipe recipe, @Nullable RecipeManager recipes) {
        Optional<RecipeHolder<?>> holder = holder(recipe, recipes);
        if (holder.isPresent()) {
            return Optional.ofNullable(BuiltInRegistries.RECIPE_TYPE.getKey(holder.get().value().getType()));
        }
        return isCategory(recipe, BREWING) ? Optional.of(PatternFaces.BREWING) : Optional.empty();
    }

    /** The game recipe id of an EMI recipe, when it is backed by or named after one in {@code recipes}. */
    static Optional<ResourceLocation> recipeId(EmiRecipe recipe, @Nullable RecipeManager recipes) {
        return holder(recipe, recipes).map(RecipeHolder::id);
    }

    private static Optional<RecipeHolder<?>> holder(EmiRecipe recipe, @Nullable RecipeManager recipes) {
        RecipeHolder<?> backing = recipe.getBackingRecipe();
        if (backing != null) {
            return Optional.of(backing);
        }
        ResourceLocation id = recipe.getId();
        return id == null || recipes == null ? Optional.empty() : recipes.byKey(id);
    }

    static final ResourceLocation BREWING = ResourceLocation.withDefaultNamespace("brewing");

    /** The ids of EMI's vanilla categories (its fields for them stay empty until EMI's runtime is up). */
    static final ResourceLocation CRAFTING = ResourceLocation.withDefaultNamespace("crafting");

    static boolean isCategory(EmiRecipe recipe, ResourceLocation category) {
        return recipe.getCategory().getId().equals(category);
    }
}
