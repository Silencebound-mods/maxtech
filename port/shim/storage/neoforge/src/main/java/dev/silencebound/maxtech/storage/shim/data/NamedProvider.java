package dev.silencebound.maxtech.storage.shim.data;

import java.util.concurrent.CompletableFuture;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;

/**
 * A data provider under another name. 1.21.1's {@code RecipeProvider.getName()} is a final "Recipes" and a data run
 * refuses two providers of one name, so Storage's second recipe provider (the machine recipes, beside the declared
 * content's) runs under its own. Datagen only.
 */
public record NamedProvider(String name, DataProvider provider) implements DataProvider {
    @Override
    public CompletableFuture<?> run(CachedOutput output) {
        return provider.run(output);
    }

    @Override
    public String getName() {
        return name;
    }
}
