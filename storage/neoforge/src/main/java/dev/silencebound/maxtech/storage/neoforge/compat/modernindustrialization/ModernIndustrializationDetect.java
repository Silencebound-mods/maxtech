package dev.silencebound.maxtech.storage.neoforge.compat.modernindustrialization;

import aztech.modern_industrialization.machines.recipe.MachineRecipe;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import org.jspecify.annotations.Nullable;

/**
 * Auto-detection for Modern Industrialization's single-block machines (steam, steel and electric tiers) through its one
 * machine recipe class. An item input with probability 0 is not used up and comes back; any other input counts in full.
 * Item outputs keep their probability as a chance; a fluid output made only by chance is left out, since a recipe here
 * gives fluids no chance. Furnaces run vanilla smelting. Multiblocks take items through hatches shared by all of them
 * and are left to the datapack map, as is a recipe's EU, which the machine's tier must allow. Load only with Modern
 * Industrialization.
 */
public final class ModernIndustrializationDetect {
    /** Modern Industrialization's mod id. */
    public static final String MOD_ID = "modern_industrialization";
    /** Machines in each tier: steam (bronze), steel and electric. */
    private static final String[] BRONZE = {"compressor", "cutting_machine", "macerator", "mixer"};
    private static final String[] STEEL_AND_ELECTRIC = {"compressor", "cutting_machine", "macerator", "mixer", "packer",
            "unpacker", "wiremill"};
    /** Electric machines without a tier in their id. */
    private static final String[] ELECTRIC_ONLY = {"assembler", "centrifuge", "chemical_reactor", "distillery",
            "electrolyzer", "polarizer"};

    private ModernIndustrializationDetect() {
    }

    /** Registers the blocks and the reader; called once during mod construction with the mod loaded. */
    public static void register() {
        RecipeReader reader = RecipeReader.of(ModernIndustrializationDetect::read);
        for (String machine : BRONZE) {
            machine("bronze_" + machine, machine, reader);
        }
        for (String machine : STEEL_AND_ELECTRIC) {
            machine("steel_" + machine, machine, reader);
            machine("electric_" + machine, machine, reader);
        }
        for (String machine : ELECTRIC_ONLY) {
            machine(machine, machine, reader);
        }
        ResourceLocation smelting = ResourceLocation.withDefaultNamespace("smelting");
        for (String tier : new String[]{"bronze", "steel", "electric"}) {
            WorkerRecipeTypes.register(id(tier + "_furnace"), smelting);
        }
    }

    private static void machine(String block, String type, RecipeReader reader) {
        WorkerRecipeTypes.register(id(block), id(type));
        WorkerRecipeTypes.reader(id(type), reader);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** One machine recipe; null for any other. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        if (!(holder.value() instanceof MachineRecipe recipe)) {
            return null;
        }
        ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        if (type == null) {
            return null;
        }
        DetectBuilder builder = new DetectBuilder();
        for (MachineRecipe.ItemInput input : recipe.itemInputs) {
            builder.item(input.ingredient(), input.amount(), input.probability() <= 0f);
        }
        for (MachineRecipe.FluidInput input : recipe.fluidInputs) {
            if (input.amount() < 1 || input.amount() > Integer.MAX_VALUE) {
                builder.unreadable();
            } else {
                builder.fluid(new SizedFluidIngredient(input.fluid(), (int) input.amount()));
            }
        }
        for (MachineRecipe.ItemOutput output : recipe.itemOutputs) {
            builder.output(output.getStack(), output.probability());
        }
        for (MachineRecipe.FluidOutput output : recipe.fluidOutputs) {
            if (output.probability() >= 1f && output.amount() <= Integer.MAX_VALUE) {
                builder.output(new FluidStack(output.fluid(), (int) output.amount()));
            }
        }
        return builder.build(holder.id(), type, Recipe.Mode.PROCESSING);
    }
}
