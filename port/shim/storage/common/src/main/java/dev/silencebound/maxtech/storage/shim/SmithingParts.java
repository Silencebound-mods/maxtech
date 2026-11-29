package dev.silencebound.maxtech.storage.shim;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipe;

/**
 * Port only: 26.1's {@code SmithingRecipe.templateIngredient()}, {@code baseIngredient()} and
 * {@code additionIngredient()}. 1.21.1's smithing recipes keep their ingredients in package-private fields, so they
 * are read from the recipe's own serialized form ({@code template}, {@code base}, {@code addition}, as vanilla's
 * transform and trim recipes write them). A recipe that writes none of them has no such slot here; an empty
 * ingredient counts as none, as 26.1's empty optional. Server thread (recipes are read only).
 */
public final class SmithingParts {
    private SmithingParts() {
    }

    /** The template slot's ingredient, if the recipe has one. */
    public static Optional<Ingredient> template(SmithingRecipe recipe) {
        return part(recipe, "template");
    }

    /** The base slot's ingredient; an empty ingredient when the recipe writes none. */
    public static Ingredient base(SmithingRecipe recipe) {
        return part(recipe, "base").orElse(Ingredient.EMPTY);
    }

    /** The addition slot's ingredient, if the recipe has one. */
    public static Optional<Ingredient> addition(SmithingRecipe recipe) {
        return part(recipe, "addition");
    }

    @SuppressWarnings("unchecked")
    private static Optional<Ingredient> part(SmithingRecipe recipe, String field) {
        MapCodec<SmithingRecipe> codec = ((RecipeSerializer<SmithingRecipe>) recipe.getSerializer()).codec();
        Optional<JsonElement> json = codec.codec().encodeStart(JsonOps.INSTANCE, recipe).result();
        if (json.isEmpty() || !(json.get() instanceof JsonObject object) || !object.has(field)) {
            return Optional.empty();
        }
        return Ingredient.CODEC.parse(JsonOps.INSTANCE, object.get(field)).result()
                .filter(ingredient -> !ingredient.isEmpty());
    }
}
