package dev.silencebound.maxtech.storage.neoforge.compat.jei;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternFaces;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.vanilla.IJeiBrewingRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * How a recipe JEI shows reaches the Recipe Book editor ({@link TerminalTransferHandlers}): its inputs and outputs,
 * each as its shown item or fluid with its amount and the tag it came from, and the recipe type and id when JEI shows a
 * vanilla recipe holder (brewing gets JEI's brewing id). Client only.
 */
final class PatternTransferHandler {
    private PatternTransferHandler() {
    }

    /** The recipe type of a recipe JEI shows: a vanilla holder's, JEI's brewing id for brewing; else empty. */
    static Optional<ResourceLocation> recipeType(Object recipe) {
        if (recipe instanceof RecipeHolder<?> holder) {
            return Optional.ofNullable(BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType()));
        }
        return recipe instanceof IJeiBrewingRecipe ? Optional.of(PatternFaces.BREWING) : Optional.empty();
    }

    /** The id of a recipe JEI shows as a vanilla holder; else empty. */
    static Optional<ResourceLocation> recipeId(Object recipe) {
        return recipe instanceof RecipeHolder<?> holder ? Optional.of(holder.id()) : Optional.empty();
    }

    static List<PatternTransfer.Entry> entries(List<IRecipeSlotView> views, int limit) {
        List<PatternTransfer.Entry> entries = new ArrayList<>();
        for (IRecipeSlotView view : views) {
            if (entries.size() >= limit) {
                break;
            }
            Optional<ITypedIngredient<?>> shown = view.getDisplayedIngredient();
            if (shown.isEmpty()) {
                continue;
            }
            Optional<ResourceLocation> tag = view.getTagKey().map(TagKey::location);
            Object ingredient = shown.get().getIngredient();
            if (ingredient instanceof ItemStack stack && !stack.isEmpty()) {
                entries.add(new PatternTransfer.Entry(StorageKeys.of(ItemKey.of(stack.copyWithCount(1))),
                        stack.getCount(), tag, 1f));
            } else if (ingredient instanceof FluidStack fluid && !fluid.isEmpty()) {
                entries.add(new PatternTransfer.Entry(
                        StorageKeys.of(FluidKey.of(fluid.getFluid(), fluid.getComponentsPatch())), fluid.getAmount(),
                        tag, 1f));
            }
        }
        return entries;
    }
}
