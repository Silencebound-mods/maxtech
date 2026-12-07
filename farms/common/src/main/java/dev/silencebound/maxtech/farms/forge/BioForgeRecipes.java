package dev.silencebound.maxtech.farms.forge;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.material.FarmsOre;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MaterialTags;
import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeBuilder;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeShape;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntSupplier;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

/**
 * The bio-forge's recipe type: up to two item inputs (metal and flux) make a result and an optional byproduct; the
 * first output goes to the result slot, the second to the byproduct slot. Fuel is not part of a recipe: the forge burns
 * biomass from its own slot. How long a smelt takes comes from Farms' server config ({@code bioForge.smeltTicks}),
 * applied by {@link #adjust}; the recipe's own duration is the default its JSON carries.
 */
public final class BioForgeRecipes {
    /** The type {@code maxtech_farms:bio_forge}. */
    public static final MachineRecipeType TYPE = MachineRecipeType.define(MaxtechFarms.MOD_ID, "bio_forge",
            MachineRecipeShape.items(2, 2));

    /**
     * The default smelt time the generated recipes carry; keep it equal to the presets' {@code bioForge.smeltTicks}.
     */
    public static final int DEFAULT_TICKS = 200;

    /** Biomass one bioplastic sheet takes. */
    private static final int BIOPLASTIC_BIOMASS = 2;

    private static final TagKey<Item> INGOTS_COPPER = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "ingots/copper"));
    private static final TagKey<Item> INGOTS_IRON = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "ingots/iron"));

    private BioForgeRecipes() {
    }

    /**
     * Loads the class so the recipe type registers during mod construction; called from {@link MaxtechFarms#init()}.
     * Also gives the type its recipe viewer page and KubeJS schema, with the bio-forge as the machine.
     */
    public static void init() {
        MachineRecipeViews.register(TYPE, BioForgeContent.BIO_FORGE_ITEM,
                recipe -> adjust(recipe, FarmsServerConfig::bioForgeSmeltTicks));
    }

    /** {@code recipe} with the configured smelt time in place of its duration; the same input gives an equal result. */
    public static MachineRecipe adjust(MachineRecipe recipe, IntSupplier smeltTicks) {
        int ticks = Math.max(1, smeltTicks.getAsInt());
        if (recipe.duration() == ticks) {
            return recipe;
        }
        return new MachineRecipe(recipe.type(), recipe.mode(), recipe.inputs(), recipe.tankInputs(), recipe.outputs(),
                recipe.tankOutputs(), recipe.energyPerTick(), ticks);
    }

    /** Whether any bio-forge recipe in {@code recipes} has an item input that {@code stack} satisfies. */
    public static boolean takes(RecipeManager recipes, ItemStack stack) {
        for (RecipeHolder<MachineRecipe> holder : recipes.getAllRecipesFor(TYPE.recipeType())) {
            for (ItemInput input : holder.value().inputs()) {
                if (input.ingredient().test(stack)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Farms' own bio-forge recipes, by id: the four alloys (metals by {@code c:} tags, flux biomass, bone meal or void
     * salt), raw cinderite, which gives its ingot and nitrate dust, and bioplastic from biomass. Datagen writes these;
     * the unit tests match them. Call after registration.
     */
    public static Map<ResourceLocation, MachineRecipe> builtIn(HolderGetter<Item> items) {
        Map<ResourceLocation, MachineRecipe> recipes = new LinkedHashMap<>();
        recipes.put(MaxtechFarms.id("bio_forge/bio_bronze_ingot"),
                MachineRecipeBuilder.of(TYPE, items).input(INGOTS_COPPER, 1).input(Items.BONE_MEAL, 1)
                        .output(BioForgeContent.BIO_BRONZE_INGOT.get(), 1).duration(DEFAULT_TICKS).build());
        recipes.put(MaxtechFarms.id("bio_forge/verdant_steel_ingot"),
                MachineRecipeBuilder.of(TYPE, items).input(INGOTS_IRON, 1).input(BioForgeContent.BIOMASS.get(), 1)
                        .output(BioForgeContent.VERDANT_STEEL_INGOT.get(), 1).duration(DEFAULT_TICKS).build());
        recipes.put(MaxtechFarms.id("bio_forge/ember_alloy_ingot"),
                MachineRecipeBuilder.of(TYPE, items).input(MaterialTags.item("ingots", FarmsOre.CINDERITE), 1)
                        .input(BioForgeContent.BIOMASS.get(), 1).output(BioForgeContent.EMBER_ALLOY_INGOT.get(), 1)
                        .duration(DEFAULT_TICKS).build());
        recipes.put(MaxtechFarms.id("bio_forge/void_alloy_ingot"),
                MachineRecipeBuilder.of(TYPE, items).input(MaterialTags.item("ingots", FarmsOre.VITRIUM), 1)
                        .input(MaterialTags.item("gems", FarmsOre.VOID_SALT), 1)
                        .output(BioForgeContent.VOID_ALLOY_INGOT.get(), 1).duration(DEFAULT_TICKS).build());
        // Farms' own raw cinderite, as in its furnace recipe, so another mod's cinderite never turns into Farms'.
        recipes.put(MaxtechFarms.id("bio_forge/cinderite_ingot_and_nitrate"),
                MachineRecipeBuilder.of(TYPE, items).input(MaterialContent.RAW_CINDERITE.get(), 1)
                        .output(MaterialContent.CINDERITE_INGOT.get(), 1).output(BioForgeContent.NITRATE_DUST.get(), 1)
                        .duration(DEFAULT_TICKS).build());
        // Bioplastic from biomass alone: two make one sheet.
        recipes.put(MaxtechFarms.id("bio_forge/bioplastic"),
                MachineRecipeBuilder.of(TYPE, items).input(BioForgeContent.BIOMASS.get(), BIOPLASTIC_BIOMASS)
                        .output(BioForgeContent.BIOPLASTIC.get(), 1).duration(DEFAULT_TICKS).build());
        return recipes;
    }
}
