package dev.silencebound.maxtech.storage.neoforge.compat.mekanism;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.detect.DetectReason;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import java.util.List;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.recipes.ChemicalChemicalToChemicalRecipe;
import mekanism.api.recipes.CombinerRecipe;
import mekanism.api.recipes.ItemStackChemicalToItemStackRecipe;
import mekanism.api.recipes.ItemStackToChemicalRecipe;
import mekanism.api.recipes.ItemStackToItemStackRecipe;
import mekanism.api.recipes.MekanismRecipeTypes;
import mekanism.api.recipes.SawmillRecipe;
import mekanism.api.recipes.ingredients.ChemicalStackIngredient;
import mekanism.api.recipes.ingredients.ItemStackIngredient;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jspecify.annotations.Nullable;

/**
 * Auto-detection for Mekanism's item and chemical processing machines and their factories (recipe book PR 9): which
 * recipe types each block runs and how its recipes read, through Mekanism's api only. Chemical inputs and outputs need
 * Storage's chemical type; without it such a recipe is listed greyed ({@link DetectReason#NEEDS_CHEMICALS}). A chemical
 * used per tick counts as {@value #PER_TICK_TICKS} ticks' worth per craft, the machines' base time, as Mekanism's own
 * EMI pages show it. The energized smelter runs vanilla smelting. Machines working gases from fluids or energy (the
 * separator, washer, rotary condensentrator) are left to the datapack map. Load only with Mekanism.
 */
public final class MekanismDetect {
    /** The base processing time of Mekanism's chemical-using machines ({@code BASE_TICKS_REQUIRED}). */
    static final long PER_TICK_TICKS = 200;
    private static final String[] TIERS = {"basic", "advanced", "elite", "ultimate"};

    private MekanismDetect() {
    }

    /** Registers the blocks and readers; called once during mod construction with Mekanism loaded. */
    public static void register() {
        machine("enrichment_chamber", "enriching", MekanismRecipeTypes.NAME_ENRICHING);
        machine("crusher", "crushing", MekanismRecipeTypes.NAME_CRUSHING);
        machine("energized_smelter", "smelting", ResourceLocation.withDefaultNamespace("smelting"));
        machine("osmium_compressor", "compressing", MekanismRecipeTypes.NAME_COMPRESSING);
        machine("combiner", "combining", MekanismRecipeTypes.NAME_COMBINING);
        machine("purification_chamber", "purifying", MekanismRecipeTypes.NAME_PURIFYING);
        machine("chemical_injection_chamber", "injecting", MekanismRecipeTypes.NAME_INJECTING);
        machine("metallurgic_infuser", "infusing", MekanismRecipeTypes.NAME_METALLURGIC_INFUSING);
        machine("precision_sawmill", "sawing", MekanismRecipeTypes.NAME_SAWING);
        machine("chemical_oxidizer", null, MekanismRecipeTypes.NAME_OXIDIZING);
        machine("chemical_infuser", null, MekanismRecipeTypes.NAME_CHEMICAL_INFUSING);
        RecipeReader reader = RecipeReader.of(MekanismDetect::read);
        for (ResourceLocation type : List.of(MekanismRecipeTypes.NAME_ENRICHING, MekanismRecipeTypes.NAME_CRUSHING,
                MekanismRecipeTypes.NAME_COMPRESSING, MekanismRecipeTypes.NAME_COMBINING,
                MekanismRecipeTypes.NAME_PURIFYING, MekanismRecipeTypes.NAME_INJECTING,
                MekanismRecipeTypes.NAME_METALLURGIC_INFUSING, MekanismRecipeTypes.NAME_SAWING,
                MekanismRecipeTypes.NAME_OXIDIZING, MekanismRecipeTypes.NAME_CHEMICAL_INFUSING)) {
            WorkerRecipeTypes.reader(type, reader);
        }
    }

    /** The machine {@code block} and, for a factory type, its four tiers of factories run {@code type}. */
    private static void machine(String block, @Nullable String factory, ResourceLocation type) {
        WorkerRecipeTypes.register(ResourceLocation.fromNamespaceAndPath(ChemicalCellContent.MEKANISM, block), type);
        if (factory != null) {
            for (String tier : TIERS) {
                WorkerRecipeTypes.register(ResourceLocation.fromNamespaceAndPath(ChemicalCellContent.MEKANISM,
                        tier + "_" + factory + "_factory"), type);
            }
        }
    }

    /** One Mekanism recipe of the kinds above; null for any other. */
    static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        DetectBuilder builder = new DetectBuilder();
        @Nullable
        ResourceLocation type;
        switch (holder.value()) {
            case ItemStackToItemStackRecipe recipe -> {
                item(builder, recipe.getInput());
                builder.output(first(recipe.getOutputDefinition()));
                type = typeId(holder);
            }
            case CombinerRecipe recipe -> {
                item(builder, recipe.getMainInput());
                item(builder, recipe.getExtraInput());
                builder.output(first(recipe.getOutputDefinition()));
                type = typeId(holder);
            }
            case SawmillRecipe recipe -> {
                item(builder, recipe.getInput());
                builder.output(first(recipe.getMainOutputDefinition()));
                builder.output(first(recipe.getSecondaryOutputDefinition()), (float) recipe.getSecondaryChance());
                type = typeId(holder);
            }
            case ItemStackChemicalToItemStackRecipe recipe -> {
                item(builder, recipe.getItemInput());
                chemical(builder, recipe.getChemicalInput(), recipe.perTickUsage());
                builder.output(first(recipe.getOutputDefinition()));
                type = typeId(holder);
            }
            case ItemStackToChemicalRecipe recipe -> {
                item(builder, recipe.getInput());
                chemicalOutput(builder, recipe.getOutputDefinition());
                type = typeId(holder);
            }
            case ChemicalChemicalToChemicalRecipe recipe -> {
                chemical(builder, recipe.getLeftInput(), false);
                chemical(builder, recipe.getRightInput(), false);
                chemicalOutput(builder, recipe.getOutputDefinition());
                type = typeId(holder);
            }
            default -> {
                return null;
            }
        }
        return type == null ? null : builder.build(holder.id(), type, Recipe.Mode.PROCESSING);
    }

    private static @Nullable ResourceLocation typeId(RecipeHolder<?> holder) {
        return BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType());
    }

    private static void item(DetectBuilder builder, ItemStackIngredient input) {
        builder.item(input.ingredient().ingredient(), input.ingredient().count());
    }

    private static ItemStack first(List<ItemStack> stacks) {
        return stacks.isEmpty() ? ItemStack.EMPTY : stacks.getFirst();
    }

    /** A chemical input as its first chemical; greyed without Storage's chemical type. */
    private static void chemical(DetectBuilder builder, ChemicalStackIngredient input, boolean perTick) {
        List<ChemicalStack> shown = input.getRepresentations();
        StoredKey<?> key = shown.isEmpty() ? null : ChemicalIngredients.key(shown.getFirst());
        if (shown.isEmpty()) {
            builder.unreadable();
        } else if (key == null) {
            builder.blocked(DetectReason.NEEDS_CHEMICALS);
        } else {
            builder.exact(key, perTick ? input.amount() * PER_TICK_TICKS : input.amount());
        }
    }

    /** A chemical output; without Storage's chemical type the recipe has nothing to show and is left out. */
    private static void chemicalOutput(DetectBuilder builder, List<ChemicalStack> outputs) {
        if (outputs.isEmpty()) {
            builder.unreadable();
            return;
        }
        ChemicalStack output = outputs.getFirst();
        StoredKey<?> key = ChemicalIngredients.key(output);
        if (key == null) {
            builder.unreadable();
        } else {
            builder.output(key, output.getAmount());
        }
    }
}
