package dev.silencebound.maxtech.storage.neoforge.compat.actuallyadditions;

import de.ellpeck.actuallyadditions.mod.crafting.CrushingRecipe;
import de.ellpeck.actuallyadditions.mod.crafting.FermentingRecipe;
import de.ellpeck.actuallyadditions.mod.crafting.PressingRecipe;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import org.jspecify.annotations.Nullable;

/**
 * Auto-detection for Actually Additions' crusher and double crusher (two outputs, the second with its chance), canola
 * press (item to fluid) and fermenting barrel (fluid to fluid). The empowerer needs items on four display stands and
 * the atomic reconstructor works on blocks and items in the world, so both are left to the datapack map. Load only with
 * Actually Additions.
 */
public final class ActuallyAdditionsDetect {
    /** Actually Additions' mod id. */
    public static final String MOD_ID = "actuallyadditions";
    static final ResourceLocation CRUSHING = id("crushing");
    static final ResourceLocation PRESSING = id("pressing");
    static final ResourceLocation FERMENTING = id("fermenting");

    private ActuallyAdditionsDetect() {
    }

    /** Registers the blocks and readers; called once during mod construction with Actually Additions loaded. */
    public static void register() {
        WorkerRecipeTypes.register(id("crusher"), CRUSHING);
        WorkerRecipeTypes.register(id("crusher_double"), CRUSHING);
        WorkerRecipeTypes.register(id("canola_press"), PRESSING);
        WorkerRecipeTypes.register(id("fermenting_barrel"), FERMENTING);
        RecipeReader reader = RecipeReader.of(ActuallyAdditionsDetect::read);
        WorkerRecipeTypes.reader(CRUSHING, reader);
        WorkerRecipeTypes.reader(PRESSING, reader);
        WorkerRecipeTypes.reader(FERMENTING, reader);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** One crushing, pressing or fermenting recipe; null for any other. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        DetectBuilder builder = new DetectBuilder();
        ResourceLocation type;
        switch (holder.value()) {
            case CrushingRecipe recipe -> {
                builder.item(recipe.getInput(), 1);
                builder.output(recipe.getOutputOne(), recipe.getFirstChance());
                builder.output(recipe.getOutputTwo(), recipe.getSecondChance());
                type = CRUSHING;
            }
            case PressingRecipe recipe -> {
                builder.item(recipe.getInput(), 1);
                builder.output(recipe.getOutput());
                type = PRESSING;
            }
            case FermentingRecipe recipe -> {
                FluidStack input = recipe.getInput();
                if (input.isEmpty()) {
                    return null;
                }
                builder.fluid(SizedFluidIngredient.of(input));
                builder.output(recipe.getOutput());
                type = FERMENTING;
            }
            default -> {
                return null;
            }
        }
        return builder.build(holder.id(), type, Recipe.Mode.PROCESSING);
    }
}
