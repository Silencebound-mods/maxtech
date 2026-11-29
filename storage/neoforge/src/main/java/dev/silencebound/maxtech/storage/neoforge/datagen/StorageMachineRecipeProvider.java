package dev.silencebound.maxtech.storage.neoforge.datagen;

import dev.silencebound.maxtech.storage.machine.MachineRecipes;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;

/**
 * Writes the machine recipes {@link MachineRecipes} declares; they are not crafting recipes, so no item chain has them.
 */
final class StorageMachineRecipeProvider extends RecipeProvider {
    StorageMachineRecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {
        MachineRecipes.build(registries.lookupOrThrow(Registries.ITEM), output);
    }
}
