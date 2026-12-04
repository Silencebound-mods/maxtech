package dev.silencebound.maxtech.storage.neoforge.compat.oritech;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import org.jspecify.annotations.Nullable;
import rearth.oritech.init.recipes.OritechRecipe;
import rearth.oritech.util.FluidIngredient;

/**
 * Auto-detection for Oritech's processing machines: pulverizer, fragment forge, assembler, foundry, centrifuge (with
 * and without its fluid addon), atomic forge, refinery and cooler. All share one recipe class with item and fluid
 * inputs and outputs; Oritech's fluid amounts on NeoForge are millibuckets. Generators, the deep drill, the laser and
 * the particle accelerator make things from fuel or from nothing and are left out. Load only with Oritech.
 */
public final class OritechDetect {
    /** Oritech's mod id. */
    public static final String MOD_ID = "oritech";
    /** The recipe types read here, each with the block that runs it. */
    private static final String[][] MACHINES = {{"pulverizer_block", "pulverizer"}, {"fragment_forge_block", "grinder"},
            {"assembler_block", "assembler"}, {"foundry_block", "foundry"}, {"centrifuge_block", "centrifuge"},
            {"centrifuge_block", "centrifuge_fluid"}, {"atomic_forge_block", "atomic_forge"},
            {"refinery_block", "refinery"}, {"cooler_block", "cooler"}};

    private OritechDetect() {
    }

    /** Registers the blocks and the reader; called once during mod construction with Oritech loaded. */
    public static void register() {
        RecipeReader reader = RecipeReader.of(OritechDetect::read);
        for (String[] machine : MACHINES) {
            ResourceLocation type = id(machine[1]);
            WorkerRecipeTypes.register(id(machine[0]), type);
            WorkerRecipeTypes.reader(type, reader);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /**
     * A fluid input, if the recipe has one: Oritech marks none with an ingredient of {@code minecraft:empty} and amount
     * 0, which {@code isEmpty()} does not catch. A tag keeps its tag; a fluid id naming no fluid (a removed mod's) or
     * an amount past an int spoils the recipe.
     */
    private static void fluid(DetectBuilder builder, @Nullable FluidIngredient fluid) {
        if (fluid == null || fluid.isEmpty() || fluid.amount() < 1) {
            return;
        }
        long amount = fluid.amount();
        if (amount > Integer.MAX_VALUE) {
            builder.unreadable();
        } else if (fluid.hasTag()) {
            builder.fluid(SizedFluidIngredient.of(fluid.getTag(), (int) amount));
        } else if (fluid.getFluid().isSame(Fluids.EMPTY)) {
            builder.unreadable();
        } else {
            builder.fluid(SizedFluidIngredient.of(fluid.getFluid(), (int) amount));
        }
    }

    /** One Oritech machine recipe; null for any other. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        if (!(holder.value() instanceof OritechRecipe recipe)) {
            return null;
        }
        ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        if (type == null) {
            return null;
        }
        DetectBuilder builder = new DetectBuilder();
        for (Ingredient input : recipe.getInputs()) {
            builder.item(input, 1);
        }
        fluid(builder, recipe.getFluidInput());
        for (ItemStack output : recipe.getResults()) {
            builder.output(output);
        }
        for (dev.architectury.fluid.FluidStack output : recipe.getFluidOutputs()) {
            if (!output.isEmpty()) {
                builder.output(
                        new FluidStack(output.getFluid(), (int) Math.min(Integer.MAX_VALUE, output.getAmount())));
            }
        }
        return builder.build(holder.id(), type, Recipe.Mode.PROCESSING);
    }
}
