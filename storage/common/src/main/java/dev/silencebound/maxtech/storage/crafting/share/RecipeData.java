package dev.silencebound.maxtech.storage.crafting.share;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.book.RecipeChecks;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import io.netty.handler.codec.DecoderException;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.Nullable;

/**
 * The recipes a Recipe data item holds (batch D, commit 2): up to {@link #MAX_RECIPES} manual or recorded recipes,
 * copied with their ids, switches and priorities. The data comes from players (commands, a modified client in
 * creative), so both codecs refuse more than {@link #MAX_RECIPES} recipes, an id held twice, another source and
 * anything out of the editor's ranges ({@link RecipeChecks#ranges}); the stream codec sends each recipe on its own, so
 * a full item is not cut by the one-tag size limit of a whole-component tag.
 *
 * @param recipes
 *            the recipes in the book's order
 */
public record RecipeData(List<Recipe> recipes) {
    /** The most recipes one item holds: the top memory tier's (owner, batch D). */
    public static final int MAX_RECIPES = 2048;
    public static final RecipeData EMPTY = new RecipeData(List.of());

    /** As saved: a list of recipes in the book's format. */
    public static final Codec<RecipeData> CODEC = RecipeCodecs.RECIPE.listOf(0, MAX_RECIPES).comapFlatMap(list -> {
        String problem = problem(list);
        return problem == null ? DataResult.success(new RecipeData(list)) : DataResult.error(() -> problem);
    }, RecipeData::recipes);

    /** As sent: a count, then each recipe through {@link RecipeCodecs#STREAM_CODEC}. */
    public static final StreamCodec<RegistryFriendlyByteBuf, RecipeData> STREAM_CODEC = StreamCodec
            .of((buffer, data) -> {
                buffer.writeVarInt(data.recipes().size());
                for (Recipe recipe : data.recipes()) {
                    RecipeCodecs.STREAM_CODEC.encode(buffer, recipe);
                }
            }, buffer -> {
                int size = buffer.readVarInt();
                if (size < 0 || size > MAX_RECIPES) {
                    throw new DecoderException("Recipe data with " + size + " recipes");
                }
                List<Recipe> recipes = new ArrayList<>(size);
                for (int i = 0; i < size; i++) {
                    recipes.add(RecipeCodecs.STREAM_CODEC.decode(buffer));
                }
                String problem = problem(recipes);
                if (problem != null) {
                    throw new DecoderException(problem);
                }
                return new RecipeData(recipes);
            });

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
    static @Nullable String problem(List<Recipe> recipes) {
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
