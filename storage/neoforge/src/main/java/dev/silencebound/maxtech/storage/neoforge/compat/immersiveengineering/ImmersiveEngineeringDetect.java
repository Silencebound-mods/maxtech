package dev.silencebound.maxtech.storage.neoforge.compat.immersiveengineering;

import blusunrize.immersiveengineering.api.crafting.AlloyRecipe;
import blusunrize.immersiveengineering.api.crafting.ArcFurnaceRecipe;
import blusunrize.immersiveengineering.api.crafting.BlastFurnaceRecipe;
import blusunrize.immersiveengineering.api.crafting.BottlingMachineRecipe;
import blusunrize.immersiveengineering.api.crafting.CokeOvenRecipe;
import blusunrize.immersiveengineering.api.crafting.CrusherRecipe;
import blusunrize.immersiveengineering.api.crafting.FermenterRecipe;
import blusunrize.immersiveengineering.api.crafting.IngredientWithSize;
import blusunrize.immersiveengineering.api.crafting.MetalPressRecipe;
import blusunrize.immersiveengineering.api.crafting.MixerRecipe;
import blusunrize.immersiveengineering.api.crafting.RefineryRecipe;
import blusunrize.immersiveengineering.api.crafting.SawmillRecipe;
import blusunrize.immersiveengineering.api.crafting.SqueezerRecipe;
import blusunrize.immersiveengineering.api.crafting.StackWithChance;
import blusunrize.immersiveengineering.api.crafting.TagOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import org.jspecify.annotations.Nullable;

/**
 * Auto-detection for Immersive Engineering's machines, read through its api: the crusher, metal press, arc furnace,
 * kiln (alloy smelter), blast furnaces, coke oven, squeezer, fermenter, refinery, mixer, bottling machine and sawmill.
 * Every block of a multiblock has the multiblock's id, so an interface on any of its ports finds it. Secondary outputs
 * keep their chance, slag and creosote come out as extra outputs, and the metal press's mold and the refinery's
 * catalyst come back. The sawmill reads as log to planks and all its sawdust; the stripped log in between is no output.
 * Electrodes and fuel are the player's setup; the cloche makes things from nothing. Load only with Immersive
 * Engineering.
 */
public final class ImmersiveEngineeringDetect {
    /** Immersive Engineering's mod id. */
    public static final String MOD_ID = "immersiveengineering";
    /** The multiblock blocks and the recipe types they run. */
    private static final String[][] MACHINES = {{"crusher", "crusher"}, {"metal_press", "metal_press"},
            {"arc_furnace", "arc_furnace"}, {"alloy_smelter", "alloy"}, {"blast_furnace", "blast_furnace"},
            {"advanced_blast_furnace", "blast_furnace"}, {"coke_oven", "coke_oven"}, {"squeezer", "squeezer"},
            {"fermenter", "fermenter"}, {"refinery", "refinery"}, {"mixer", "mixer"},
            {"bottling_machine", "bottling_machine"}, {"sawmill", "sawmill"}};
    private static final ResourceLocation CREOSOTE = id("creosote");

    private ImmersiveEngineeringDetect() {
    }

    /** Registers the blocks and the reader; called once during mod construction with Immersive Engineering loaded. */
    public static void register() {
        RecipeReader reader = RecipeReader.of(ImmersiveEngineeringDetect::read);
        for (String[] machine : MACHINES) {
            ResourceLocation type = id(machine[1]);
            WorkerRecipeTypes.register(id(machine[0]), type);
            WorkerRecipeTypes.reader(type, reader);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** One recipe of the machines above; null for any other. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        DetectBuilder builder = new DetectBuilder();
        switch (holder.value()) {
            case CrusherRecipe recipe -> {
                builder.item(recipe.input, 1);
                output(builder, recipe.output);
                chances(builder, recipe.secondaryOutputs);
            }
            case MetalPressRecipe recipe -> {
                item(builder, recipe.input);
                builder.item(Ingredient.of(recipe.mold), 1, true);
                output(builder, recipe.output);
            }
            case ArcFurnaceRecipe recipe -> {
                item(builder, recipe.input);
                for (IngredientWithSize additive : recipe.additives) {
                    item(builder, additive);
                }
                outputs(builder, recipe.output.get());
                chances(builder, recipe.secondaryOutputs);
                output(builder, recipe.slag);
            }
            case AlloyRecipe recipe -> {
                item(builder, recipe.input0);
                item(builder, recipe.input1);
                output(builder, recipe.output);
            }
            case BlastFurnaceRecipe recipe -> {
                item(builder, recipe.input);
                output(builder, recipe.output);
                output(builder, recipe.slag);
            }
            case CokeOvenRecipe recipe -> {
                item(builder, recipe.input);
                output(builder, recipe.output);
                Fluid creosote = BuiltInRegistries.FLUID.get(CREOSOTE);
                if (recipe.creosoteOutput > 0 && !creosote.isSame(Fluids.EMPTY)) {
                    builder.output(new FluidStack(creosote, recipe.creosoteOutput));
                }
            }
            case SqueezerRecipe recipe -> {
                item(builder, recipe.input);
                builder.output(recipe.fluidOutput);
                output(builder, recipe.itemOutput);
            }
            case FermenterRecipe recipe -> {
                item(builder, recipe.input);
                builder.output(recipe.fluidOutput);
                output(builder, recipe.itemOutput);
            }
            case RefineryRecipe recipe -> {
                fluid(builder, recipe.input0);
                fluid(builder, recipe.input1);
                if (!recipe.catalyst.isEmpty()) {
                    builder.item(recipe.catalyst, 1, true);
                }
                builder.output(recipe.output);
            }
            case MixerRecipe recipe -> {
                fluid(builder, recipe.fluidInput);
                for (IngredientWithSize input : recipe.itemInputs) {
                    item(builder, input);
                }
                builder.output(recipe.fluidOutput);
            }
            case BottlingMachineRecipe recipe -> {
                for (IngredientWithSize input : recipe.inputs) {
                    item(builder, input);
                }
                fluid(builder, recipe.fluidInput);
                outputs(builder, recipe.output.get());
            }
            case SawmillRecipe recipe -> {
                builder.item(recipe.input, 1);
                output(builder, recipe.output);
                outputs(builder, recipe.secondaryStripping.get());
                outputs(builder, recipe.secondaryOutputs.get());
            }
            default -> {
                return null;
            }
        }
        ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType());
        return type == null ? null : builder.build(holder.id(), type, Recipe.Mode.PROCESSING);
    }

    private static void item(DetectBuilder builder, IngredientWithSize input) {
        builder.item(input.getBaseIngredient(), input.getCount());
    }

    /** A fluid input; a recipe without its second fluid has none there. */
    private static void fluid(DetectBuilder builder, @Nullable SizedFluidIngredient input) {
        if (input != null && input.amount() > 0) {
            builder.fluid(input);
        }
    }

    /** An item output; an empty one (a tag naming no item, no slag) adds nothing. */
    private static void output(DetectBuilder builder, @Nullable TagOutput output) {
        if (output != null) {
            builder.output(output.get());
        }
    }

    private static void outputs(DetectBuilder builder, List<ItemStack> outputs) {
        for (ItemStack output : outputs) {
            builder.output(output);
        }
    }

    private static void chances(DetectBuilder builder, List<StackWithChance> outputs) {
        for (StackWithChance output : outputs) {
            builder.output(output.stack().get(), output.chance());
        }
    }
}
