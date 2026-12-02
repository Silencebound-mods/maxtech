package dev.silencebound.maxtech.storage.neoforge.compat.create;

import com.simibubi.create.content.processing.recipe.ProcessingOutput;
import com.simibubi.create.content.processing.recipe.ProcessingRecipe;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import org.jspecify.annotations.Nullable;

/**
 * Auto-detection for Create's item and fluid processing machines only (recipe book PR 9; owner decision): the press,
 * the basin under a mixer or press, the millstone and the crushing wheels. Deployers, fans and contraptions are left
 * out. A recipe reads as its item and fluid ingredients and its outputs, chance outputs with their chance; the heat a
 * basin recipe needs is the player's setup. Load only with Create.
 */
public final class CreateDetect {
    private static final String CREATE = StockLinkContent.CREATE;

    private CreateDetect() {
    }

    /** Registers the blocks and the reader; called once during mod construction with Create loaded. */
    public static void register() {
        block("mechanical_press", "pressing");
        block("basin", "mixing");
        block("basin", "compacting");
        block("mechanical_mixer", "mixing");
        block("millstone", "milling");
        block("crushing_wheel", "crushing");
        RecipeReader reader = RecipeReader.of(CreateDetect::read);
        for (String type : new String[]{"pressing", "mixing", "compacting", "milling", "crushing"}) {
            WorkerRecipeTypes.reader(ResourceLocation.fromNamespaceAndPath(CREATE, type), reader);
        }
    }

    private static void block(String block, String type) {
        WorkerRecipeTypes.register(ResourceLocation.fromNamespaceAndPath(CREATE, block),
                ResourceLocation.fromNamespaceAndPath(CREATE, type));
    }

    /** One Create processing recipe; null for any other recipe. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        if (!(holder.value() instanceof ProcessingRecipe<?, ?> recipe)) {
            return null;
        }
        ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        if (type == null) {
            return null;
        }
        DetectBuilder builder = new DetectBuilder();
        for (Ingredient ingredient : recipe.getIngredients()) {
            builder.item(ingredient, 1);
        }
        for (SizedFluidIngredient fluid : recipe.getFluidIngredients()) {
            builder.fluid(fluid);
        }
        for (ProcessingOutput output : recipe.getRollableResults()) {
            builder.output(output.getStack(), output.getChance());
        }
        for (FluidStack fluid : recipe.getFluidResults()) {
            builder.output(fluid);
        }
        return builder.build(holder.id(), type, Recipe.Mode.PROCESSING);
    }
}
