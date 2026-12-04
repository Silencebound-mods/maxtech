package dev.silencebound.maxtech.storage.neoforge.compat.pneumaticcraft;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import me.desht.pneumaticcraft.api.crafting.recipe.FluidMixerRecipe;
import me.desht.pneumaticcraft.api.crafting.recipe.PressureChamberRecipe;
import me.desht.pneumaticcraft.api.crafting.recipe.RefineryRecipe;
import me.desht.pneumaticcraft.api.crafting.recipe.ThermoPlantRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jspecify.annotations.Nullable;

/**
 * Auto-detection for PneumaticCraft's processing machines, read through its api: the pressure chamber (through its
 * interface block, which takes the inputs and gives the outputs back), the thermopneumatic processing plant, the
 * refinery and the fluid mixer. Pressure and heat are the player's setup. A refinery recipe is listed for each output
 * count it has; the refinery runs the one matching its number of output tanks. Assembly, heat frame cooling and
 * explosion crafting have no block an interface feeds and are left to the datapack map. Load only with PneumaticCraft.
 */
public final class PneumaticCraftDetect {
    /** PneumaticCraft's mod id. */
    public static final String MOD_ID = "pneumaticcraft";
    static final ResourceLocation PRESSURE_CHAMBER = id("pressure_chamber");
    static final ResourceLocation THERMO_PLANT = id("thermo_plant");
    static final ResourceLocation REFINERY = id("refinery");
    static final ResourceLocation FLUID_MIXER = id("fluid_mixer");

    private PneumaticCraftDetect() {
    }

    /** Registers the blocks and readers; called once during mod construction with PneumaticCraft loaded. */
    public static void register() {
        WorkerRecipeTypes.register(id("pressure_chamber_interface"), PRESSURE_CHAMBER);
        WorkerRecipeTypes.register(id("thermopneumatic_processing_plant"), THERMO_PLANT);
        WorkerRecipeTypes.register(id("refinery"), REFINERY);
        WorkerRecipeTypes.register(id("fluid_mixer"), FLUID_MIXER);
        RecipeReader reader = RecipeReader.of(PneumaticCraftDetect::read);
        for (ResourceLocation type : new ResourceLocation[]{PRESSURE_CHAMBER, THERMO_PLANT, REFINERY, FLUID_MIXER}) {
            WorkerRecipeTypes.reader(type, reader);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** One recipe of the four machines; null for any other. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        DetectBuilder builder = new DetectBuilder();
        switch (holder.value()) {
            case PressureChamberRecipe recipe -> {
                for (SizedIngredient input : recipe.getInputs()) {
                    builder.item(input.ingredient(), input.count());
                }
                for (ItemStack output : recipe.getOutputs()) {
                    builder.output(output);
                }
            }
            case ThermoPlantRecipe recipe -> {
                recipe.getInputItem().ifPresent(item -> builder.item(item, 1));
                recipe.getInputFluid().ifPresent(builder::fluid);
                builder.output(recipe.getOutputItem());
                builder.output(recipe.getOutputFluid());
            }
            case RefineryRecipe recipe -> {
                builder.fluid(recipe.getInput());
                for (FluidStack output : recipe.getOutputs()) {
                    builder.output(output);
                }
            }
            case FluidMixerRecipe recipe -> {
                builder.fluid(recipe.getInput1());
                builder.fluid(recipe.getInput2());
                builder.output(recipe.getOutputItem());
                builder.output(recipe.getOutputFluid());
            }
            default -> {
                return null;
            }
        }
        ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType());
        return type == null ? null : builder.build(holder.id(), type, Recipe.Mode.PROCESSING);
    }
}
