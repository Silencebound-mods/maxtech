package dev.silencebound.maxtech.farms.neoforge.compat.jei;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgradeRecipe;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * Farms' JEI plugin. The machine recipes come from Lib's plugin; this one adds the sampler upgrades, a special crafting
 * recipe JEI cannot draw, as plain shapeless recipes on the crafting page. JEI finds it by its annotation and loads it
 * only when JEI is installed.
 */
@JeiPlugin
public final class FarmsJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = MaxtechFarms.id("jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        List<RecipeHolder<CraftingRecipe>> holders = new ArrayList<>();
        for (SamplerUpgradeRecipe.Display display : SamplerUpgradeRecipe.displays()) {
            ShapelessRecipe recipe = new ShapelessRecipe("", CraftingBookCategory.MISC, display.result(), NonNullList
                    .of(Ingredient.EMPTY, Ingredient.of(display.sampler()), Ingredient.of(display.upgrade())));
            holders.add(new RecipeHolder<>(display.id(), recipe));
        }
        registration.addRecipes(RecipeTypes.CRAFTING, holders);
    }
}
