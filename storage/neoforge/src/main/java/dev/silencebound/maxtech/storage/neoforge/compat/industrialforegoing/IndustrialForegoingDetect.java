package dev.silencebound.maxtech.storage.neoforge.compat.industrialforegoing;

import com.buuz135.industrial.recipe.DissolutionChamberRecipe;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jspecify.annotations.Nullable;

/**
 * Auto-detection for Industrial Foregoing's dissolution chamber: up to eight items and a fluid in, an item, a fluid or
 * both out. Its other recipe types belong to machines an interface cannot feed (the fluid extractor works on a placed
 * log, the laser drills and the stonework factory make things from nothing), so they are left to the datapack map. Load
 * only with Industrial Foregoing.
 */
public final class IndustrialForegoingDetect {
    /** Industrial Foregoing's mod id. */
    public static final String MOD_ID = "industrialforegoing";
    /** The dissolution chamber's block and recipe type, which share one id. */
    static final ResourceLocation DISSOLUTION = ResourceLocation.fromNamespaceAndPath(MOD_ID, "dissolution_chamber");

    private IndustrialForegoingDetect() {
    }

    /** Registers the block and reader; called once during mod construction with Industrial Foregoing loaded. */
    public static void register() {
        WorkerRecipeTypes.register(DISSOLUTION, DISSOLUTION);
        WorkerRecipeTypes.reader(DISSOLUTION, RecipeReader.of(IndustrialForegoingDetect::read));
    }

    /** One dissolution chamber recipe; null for any other. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        if (!(holder.value() instanceof DissolutionChamberRecipe recipe)) {
            return null;
        }
        DetectBuilder builder = new DetectBuilder();
        for (Ingredient ingredient : recipe.input) {
            builder.item(ingredient, 1);
        }
        if (recipe.inputFluid.amount() > 0) {
            builder.fluid(recipe.inputFluid);
        }
        builder.output(recipe.output.orElse(ItemStack.EMPTY));
        builder.output(recipe.outputFluid.orElse(FluidStack.EMPTY));
        return builder.build(holder.id(), DISSOLUTION, Recipe.Mode.PROCESSING);
    }
}
