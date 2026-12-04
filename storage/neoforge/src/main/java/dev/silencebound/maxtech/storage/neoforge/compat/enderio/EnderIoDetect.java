package dev.silencebound.maxtech.storage.neoforge.compat.enderio;

import com.enderio.enderio.content.machines.alloy.AlloySmeltingRecipe;
import com.enderio.enderio.content.machines.sag_mill.SagMillingRecipe;
import com.enderio.enderio.content.machines.slicer.SlicingRecipe;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import org.jspecify.annotations.Nullable;

/**
 * Auto-detection for Ender IO's alloy smelter (alloying, and vanilla smelting in its furnace mode), SAG mill and
 * Slice'N'Splice. SAG mill outputs keep their chance; an output whose tag names no item is left out, as the mill leaves
 * it out. The grinding ball and the slicer's axe and shears are no inputs: they stay in the machine and wear. The vat
 * is left out, since its output amount depends on the reagents put in. Load only with Ender IO.
 */
public final class EnderIoDetect {
    /** Ender IO's mod id. */
    public static final String MOD_ID = "enderio";
    static final ResourceLocation ALLOYING = id("alloy_smelting");
    static final ResourceLocation SAG_MILLING = id("sag_milling");
    static final ResourceLocation SLICING = id("slicing");

    private EnderIoDetect() {
    }

    /** Registers the blocks and readers; called once during mod construction with Ender IO loaded. */
    public static void register() {
        WorkerRecipeTypes.register(id("alloy_smelter"), ALLOYING);
        WorkerRecipeTypes.register(id("alloy_smelter"), ResourceLocation.withDefaultNamespace("smelting"));
        WorkerRecipeTypes.register(id("sag_mill"), SAG_MILLING);
        WorkerRecipeTypes.register(id("slice_and_splice"), SLICING);
        RecipeReader reader = RecipeReader.of(EnderIoDetect::read);
        WorkerRecipeTypes.reader(ALLOYING, reader);
        WorkerRecipeTypes.reader(SAG_MILLING, reader);
        WorkerRecipeTypes.reader(SLICING, reader);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** One alloying, SAG milling or slicing recipe; null for any other. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        DetectBuilder builder = new DetectBuilder();
        ResourceLocation type;
        switch (holder.value()) {
            case AlloySmeltingRecipe recipe -> {
                for (SizedIngredient input : recipe.inputs()) {
                    builder.item(input.ingredient(), input.count());
                }
                builder.output(recipe.output());
                type = ALLOYING;
            }
            case SagMillingRecipe recipe -> {
                builder.item(recipe.input(), 1);
                for (SagMillingRecipe.OutputItem output : recipe.outputs()) {
                    if (output.isPresent()) {
                        builder.output(output.getItemStack(), output.chance());
                    }
                }
                type = SAG_MILLING;
            }
            case SlicingRecipe recipe -> {
                for (Ingredient input : recipe.inputs()) {
                    builder.item(input, 1);
                }
                builder.output(recipe.output());
                type = SLICING;
            }
            default -> {
                return null;
            }
        }
        return builder.build(holder.id(), type, Recipe.Mode.PROCESSING);
    }
}
