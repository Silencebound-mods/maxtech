package dev.silencebound.maxtech.lib.neoforge.datagen;

import dev.silencebound.maxtech.lib.content.Content;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;

/**
 * The crafting recipes a mod's blocks, items and machines declared with the content builder. Its name is final
 * ("Recipes"), and a data run refuses two providers of one name: a mod's run holds one recipe provider.
 */
final class ContentRecipeProvider extends RecipeProvider {
    private final Content content;

    ContentRecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries, Content content) {
        super(output, registries);
        this.content = content;
    }

    @Override
    protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {
        ContentDatagen.recipes(content, registries.lookupOrThrow(Registries.ITEM), output);
    }
}
