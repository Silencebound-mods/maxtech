package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.mixer.MixerRecipes;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeBuilder;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgradeRecipe;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.recipes.SpecialRecipeBuilder;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.common.Tags;

/** Farms' crafting recipes; inputs by {@code c:} tags where one exists. */
final class FarmsRecipeProvider extends RecipeProvider {
    private FarmsRecipeProvider(HolderLookup.Provider registries, RecipeOutput output) {
        super(registries, output);
    }

    @Override
    protected void buildRecipes() {
        shaped(RecipeCategory.TOOLS, FarmsContent.SAMPLER.get()).pattern(" B ").pattern("IRI").pattern(" C ")
                .define('B', Items.GLASS_BOTTLE).define('I', Tags.Items.INGOTS_IRON)
                .define('R', Tags.Items.DUSTS_REDSTONE).define('C', Tags.Items.INGOTS_COPPER)
                .unlockedBy("has_redstone", has(Tags.Items.DUSTS_REDSTONE)).save(output);
        vial("iron", Tags.Items.NUGGETS_IRON);
        vial("gold", Tags.Items.NUGGETS_GOLD);
        upgrade(SamplerUpgrades.Kind.RANGE, Tags.Items.ENDER_PEARLS);
        upgrade(SamplerUpgrades.Kind.SPEED, Tags.Items.DUSTS_REDSTONE);
        SpecialRecipeBuilder.special(SamplerUpgradeRecipe::new).save(output, MaxtechFarms.MOD_ID + ":sampler_upgrade");
        shaped(RecipeCategory.MISC, FarmsContent.LAB_HUB_ITEM.get()).pattern("IGI").pattern("CFC").pattern("IRI")
                .define('I', Tags.Items.INGOTS_IRON).define('G', Tags.Items.GLASS_BLOCKS)
                .define('C', Tags.Items.INGOTS_COPPER).define('F', Tags.Items.PLAYER_WORKSTATIONS_FURNACES)
                .define('R', Tags.Items.DUSTS_REDSTONE).unlockedBy("has_copper", has(Tags.Items.INGOTS_COPPER))
                .save(output);
        shaped(RecipeCategory.MISC, LabTubes.TUBE.item().get(), 4).pattern("GCG").define('G', Tags.Items.GLASS_PANES)
                .define('C', Tags.Items.INGOTS_COPPER).unlockedBy("has_copper", has(Tags.Items.INGOTS_COPPER))
                .save(output);
        shaped(RecipeCategory.MISC, FarmsContent.FLUID_PORT_ITEM.get()).pattern("ITI").pattern("CBC").pattern("ITI")
                .define('I', Tags.Items.INGOTS_IRON).define('T', LabTubes.TUBE.item().get())
                .define('C', Tags.Items.INGOTS_COPPER).define('B', Tags.Items.BUCKETS_EMPTY)
                .unlockedBy("has_lab_tube", has(LabTubes.TUBE.item().get())).save(output);
        shaped(RecipeCategory.MISC, FarmsContent.MIXER_ITEM.get()).pattern("IGI").pattern("CBC").pattern("IRI")
                .define('I', Tags.Items.INGOTS_IRON).define('G', Tags.Items.GLASS_BLOCKS)
                .define('C', Tags.Items.INGOTS_COPPER).define('B', Tags.Items.BUCKETS_EMPTY)
                .define('R', Tags.Items.DUSTS_REDSTONE).unlockedBy("has_copper", has(Tags.Items.INGOTS_COPPER))
                .save(output);
        shaped(RecipeCategory.MISC, FarmsContent.GEL_VAT_ITEM.get()).pattern("GSG").pattern("GTG").pattern("III")
                .define('G', Tags.Items.GLASS_BLOCKS).define('S', Tags.Items.SLIME_BALLS)
                .define('T', LabTubes.TUBE.item().get()).define('I', Tags.Items.INGOTS_IRON)
                .unlockedBy("has_lab_tube", has(LabTubes.TUBE.item().get())).save(output);
        canister(FarmsContent.CANISTER_SMALL.get(), Tags.Items.INGOTS_IRON);
        canister(FarmsContent.CANISTER_MEDIUM.get(), Tags.Items.INGOTS_GOLD);
        canister(FarmsContent.CANISTER_LARGE.get(), Tags.Items.GEMS_DIAMOND);
        // Each medium is water plus one additive of its dimension: bone meal (basic), magma cream or nether wart
        // (enriched, Nether), chorus fruit (advanced, End). The recipe says what is mixed; the amounts, the time and
        // the MU shown here are the defaults, while the mixer's numbers come from Farms' server config (MixerNumbers),
        // so keep them equal to the preset defaults.
        medium(registries, output, Items.BONE_MEAL, NutrientFluids.BASIC_SOURCE.get(), 100, 10, "basic_medium");
        medium(registries, output, Items.MAGMA_CREAM, NutrientFluids.ENRICHED_SOURCE.get(), 200, 20,
                "enriched_medium_magma_cream");
        medium(registries, output, Items.NETHER_WART, NutrientFluids.ENRICHED_SOURCE.get(), 200, 20,
                "enriched_medium_nether_wart");
        medium(registries, output, Items.CHORUS_FRUIT, NutrientFluids.ADVANCED_SOURCE.get(), 400, 40,
                "advanced_medium");
    }

    private void medium(HolderLookup.Provider registries, RecipeOutput output, Item additive, Fluid medium, int ticks,
            int muPerTick, String name) {
        MachineRecipeBuilder.of(MixerRecipes.TYPE, registries.lookupOrThrow(Registries.ITEM)).input(additive, 1)
                .tankInput(MixerRecipes.WATER, 1000).tankOutput(medium, 1000).energyPerTick(muPerTick).duration(ticks)
                .save(output, MaxtechFarms.id("mixer/" + name));
    }

    private void vial(String metal, TagKey<Item> nugget) {
        shapeless(RecipeCategory.MISC, FarmsContent.VIAL.get(), 4).requires(Items.GLASS_BOTTLE).requires(nugget)
                .unlockedBy("has_sampler", has(FarmsContent.SAMPLER.get()))
                .save(output, MaxtechFarms.MOD_ID + ":vial_from_" + metal + "_nugget");
    }

    /** An upgrade item: four of the tier's metal around the kind's centre ingredient (copper, iron, diamond). */
    private void upgrade(SamplerUpgrades.Kind kind, TagKey<Item> centre) {
        List<TagKey<Item>> metals = List.of(Tags.Items.INGOTS_COPPER, Tags.Items.INGOTS_IRON, Tags.Items.GEMS_DIAMOND);
        for (int tier = 1; tier <= SamplerUpgrades.MAX_TIER; tier++) {
            TagKey<Item> metal = metals.get(tier - 1);
            shaped(RecipeCategory.MISC, FarmsContent.upgrade(kind, tier).get()).pattern(" M ").pattern("MCM")
                    .pattern(" M ").define('M', metal).define('C', centre)
                    .unlockedBy("has_sampler", has(FarmsContent.SAMPLER.get())).save(output);
        }
    }

    private void canister(Item canister, TagKey<Item> material) {
        shaped(RecipeCategory.MISC, canister).pattern(" M ").pattern("MPM").pattern(" M ").define('M', material)
                .define('P', Tags.Items.GLASS_PANES).unlockedBy("has_material", has(material)).save(output);
    }

    /** Runs the provider in {@code runData}. */
    static final class Runner extends RecipeProvider.Runner {
        Runner(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, registries);
        }

        @Override
        protected RecipeProvider createRecipeProvider(HolderLookup.Provider registries, RecipeOutput output) {
            return new FarmsRecipeProvider(registries, output);
        }

        @Override
        public String getName() {
            return "Farms recipes";
        }
    }
}
