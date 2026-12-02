package dev.silencebound.maxtech.storage.crafting.detect;

import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jspecify.annotations.Nullable;

/**
 * Reads every recipe of one recipe type into {@link DetectedRecipe}s, once per type and datapack load. Most readers
 * convert one game recipe at a time ({@link #of}); brewing, which has no recipe type, lists its mixes itself. Server
 * thread.
 */
@FunctionalInterface
public interface RecipeReader {
    /** Converts one game recipe; null leaves it out (a special recipe, an ingredient matching nothing). */
    @FunctionalInterface
    interface Single {
        @Nullable
        DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level);
    }

    /** Hands every recipe of type {@code type} that {@code level}'s server knows to {@code sink}. */
    void read(ServerLevel level, ResourceLocation type, Consumer<DetectedRecipe> sink);

    /** A reader converting each game recipe of the type with {@code single}. */
    static RecipeReader of(Single single) {
        return (level, type, sink) -> {
            for (RecipeHolder<?> holder : WorkerRecipeIndex.recipesOf(level, type)) {
                DetectedRecipe read = single.read(holder, level);
                if (read != null) {
                    sink.accept(read);
                }
            }
        };
    }
}
