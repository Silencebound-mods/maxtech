package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.FarmsOre;
import dev.silencebound.maxtech.farms.material.MaterialTags;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mixer.MixerRecipes;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialIngredient;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialModeCondition;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgradeRecipe;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.sampler.VialRecipe;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeBuilder;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.data.recipes.SpecialRecipeBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.conditions.ICondition;
import org.jspecify.annotations.Nullable;

/** Farms' crafting recipes; inputs by {@code c:} tags where one exists. */
final class FarmsRecipeProvider extends RecipeProvider {
    FarmsRecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected void buildRecipes(RecipeOutput unswitched, HolderLookup.Provider registries) {
        // Recipes whose result the vanilla material mode turns off get its condition here.
        RecipeOutput output = MaterialSwitchData.gate(unswitched, registries);
        MaterialData.recipes(output);
        MaterialSwitchData.recipes(output);
        BioForgeData.recipes(output, registries);
        MineralVatData.recipes(output);
        SoilRackData.recipes(output);
        AnimalData.recipes(output);
        StallData.recipes(output);
        BoosterData.recipes(output, registries);
        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, FarmsContent.SAMPLER.get()).pattern(" B ").pattern("IRI")
                .pattern(" C ").define('B', Items.GLASS_BOTTLE).define('I', Tags.Items.INGOTS_IRON)
                .define('R', Tags.Items.DUSTS_REDSTONE).define('C', Tags.Items.INGOTS_COPPER)
                .unlockedBy("has_redstone", has(Tags.Items.DUSTS_REDSTONE)).save(output);
        vial(output, "iron", Tags.Items.NUGGETS_IRON);
        vial(output, "gold", Tags.Items.NUGGETS_GOLD);
        upgrade(output, SamplerUpgrades.Kind.RANGE, Tags.Items.ENDER_PEARLS);
        upgrade(output, SamplerUpgrades.Kind.SPEED, Tags.Items.DUSTS_REDSTONE);
        // The mineral upgrade (FM4): zinc around a crystal seed, in the other upgrades' pattern. Zinc is a material
        // ingredient, so the vanilla material mode takes its stand-in (copper by default).
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.upgrade(SamplerUpgrades.Kind.MINERAL, 1).get())
                .pattern(" Z ").pattern("ZSZ").pattern(" Z ")
                .define('Z', MaterialIngredient.of(MaterialTags.item("ingots", FarmsOre.ZINC)))
                .define('S', BedContent.CRYSTAL_SEED.get()).unlockedBy("has_sampler", has(FarmsContent.SAMPLER.get()))
                .save(output);
        // The botany upgrade (FM5): bone meal around a sapling, in the other upgrades' pattern; vanilla items only,
        // so it crafts in every material mode.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.upgrade(SamplerUpgrades.Kind.BOTANY, 1).get())
                .pattern(" B ").pattern("BSB").pattern(" B ").define('B', Items.BONE_MEAL)
                .define('S', ItemTags.SAPLINGS).unlockedBy("has_sampler", has(FarmsContent.SAMPLER.get())).save(output);
        // The husbandry upgrade (FM6), a placeholder until the balance pass: wheat around a lead, vanilla items only.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.upgrade(SamplerUpgrades.Kind.HUSBANDRY, 1).get())
                .pattern(" W ").pattern("WLW").pattern(" W ").define('W', Items.WHEAT).define('L', Items.LEAD)
                .unlockedBy("has_sampler", has(FarmsContent.SAMPLER.get())).save(output);
        vatUpgrade(output, VatUpgradeItem.Kind.SPEED, Tags.Items.DUSTS_REDSTONE);
        vatUpgrade(output, VatUpgradeItem.Kind.BATCH, Tags.Items.GEMS_LAPIS);
        // The player-kill card: bones and gold around an emerald, in the speed and batch cards' pattern.
        ShapedRecipeBuilder
                .shaped(RecipeCategory.MISC, FarmsContent.vatUpgrade(VatUpgradeItem.Kind.PLAYER_KILL, 1).get())
                .pattern("XMX").pattern("MCM").pattern("XMX").define('X', Tags.Items.BONES)
                .define('M', Tags.Items.INGOTS_GOLD).define('C', Tags.Items.GEMS_EMERALD)
                .unlockedBy("has_vat_cage", has(FarmsContent.VAT_CAGE_ITEM.get())).save(output);
        // Placeholder until the balance pass: amethyst and iron around a slime ball, in the other cards' pattern.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.vatUpgrade(VatUpgradeItem.Kind.SHRINK, 1).get())
                .pattern("XMX").pattern("MCM").pattern("XMX").define('X', Tags.Items.GEMS_AMETHYST)
                .define('M', Tags.Items.INGOTS_IRON).define('C', Tags.Items.SLIME_BALLS)
                .unlockedBy("has_vat_cage", has(FarmsContent.VAT_CAGE_ITEM.get())).save(output);
        // Starter mineral specimens where no beds generate (light, vanilla): a vial, a crystal seed and two items of
        // the bed's dimension.
        starterSpecimen(output, MineralBed.PHOSPHORITE, Items.MOSS_BLOCK, Items.BONE_MEAL);
        starterSpecimen(output, MineralBed.CINDERITE, Items.CRIMSON_FUNGUS, Items.MAGMA_CREAM);
        starterSpecimen(output, MineralBed.VOID_SALT, Items.CHORUS_FLOWER, Items.ENDER_PEARL);
        SpecialRecipeBuilder.special(SamplerUpgradeRecipe::new).save(output, MaxtechFarms.MOD_ID + ":sampler_upgrade");
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.LAB_HUB_ITEM.get()).pattern("IGI").pattern("CFC")
                .pattern("IRI").define('I', Tags.Items.INGOTS_IRON).define('G', Tags.Items.GLASS_BLOCKS)
                .define('C', Tags.Items.INGOTS_COPPER).define('F', Tags.Items.PLAYER_WORKSTATIONS_FURNACES)
                .define('R', Tags.Items.DUSTS_REDSTONE).unlockedBy("has_copper", has(Tags.Items.INGOTS_COPPER))
                .save(output);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, LabTubes.TUBE.item().get(), 4).pattern("GCG")
                .define('G', Tags.Items.GLASS_PANES).define('C', Tags.Items.INGOTS_COPPER)
                .unlockedBy("has_copper", has(Tags.Items.INGOTS_COPPER)).save(output);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.FLUID_PORT_ITEM.get()).pattern("ITI")
                .pattern("CBC").pattern("ITI").define('I', Tags.Items.INGOTS_IRON)
                .define('T', LabTubes.TUBE.item().get()).define('C', Tags.Items.INGOTS_COPPER)
                .define('B', Tags.Items.BUCKETS_EMPTY).unlockedBy("has_lab_tube", has(LabTubes.TUBE.item().get()))
                .save(output);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.MIXER_ITEM.get()).pattern("IGI").pattern("CBC")
                .pattern("IRI").define('I', Tags.Items.INGOTS_IRON).define('G', Tags.Items.GLASS_BLOCKS)
                .define('C', Tags.Items.INGOTS_COPPER).define('B', Tags.Items.BUCKETS_EMPTY)
                .define('R', Tags.Items.DUSTS_REDSTONE).unlockedBy("has_copper", has(Tags.Items.INGOTS_COPPER))
                .save(output);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.EXPERIMENT_BENCH_ITEM.get()).pattern("GVG")
                .pattern("CTC").pattern("IRI").define('G', Tags.Items.GLASS_BLOCKS).define('V', FarmsContent.VIAL.get())
                .define('C', Tags.Items.INGOTS_COPPER).define('T', LabTubes.TUBE.item().get())
                .define('I', Tags.Items.INGOTS_IRON).define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_lab_tube", has(LabTubes.TUBE.item().get())).save(output);
        // The bench's frame around a gel canister, with a tube to each parent's side and a diamond for the splice.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, BreedingContent.GENE_BRIDGE_ITEM.get()).pattern("GKG")
                .pattern("TDT").pattern("IRI").define('G', Tags.Items.GLASS_BLOCKS)
                .define('K', FarmsContent.CANISTER_SMALL.get()).define('T', LabTubes.TUBE.item().get())
                .define('D', Tags.Items.GEMS_DIAMOND).define('I', Tags.Items.INGOTS_IRON)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_canister", has(FarmsContent.CANISTER_SMALL.get())).save(output);
        // Cheap, as iron bars and glass are: a ghast's vat takes 64 blocks; the cost is in the medium and the cards.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.VAT_CAGE_ITEM.get(), 4).pattern("NGN")
                .pattern("G G").pattern("NGN").define('G', Tags.Items.GLASS_BLOCKS).define('N', Tags.Items.NUGGETS_IRON)
                .unlockedBy("has_lab_tube", has(LabTubes.TUBE.item().get())).save(output);
        // Cheap like the cage: two iron ingots, glass and redstone for the screen.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.VAT_CONTROLLER_ITEM.get()).pattern("IGI")
                .pattern("NRN").define('I', Tags.Items.INGOTS_IRON).define('G', Tags.Items.GLASS_BLOCKS)
                .define('N', Tags.Items.NUGGETS_IRON).define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_vat_cage", has(FarmsContent.VAT_CAGE_ITEM.get())).save(output);
        canister(output, FarmsContent.CANISTER_SMALL.get(), Tags.Items.INGOTS_IRON);
        canister(output, FarmsContent.CANISTER_MEDIUM.get(), Tags.Items.INGOTS_GOLD);
        canister(output, FarmsContent.CANISTER_LARGE.get(), Tags.Items.GEMS_DIAMOND);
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
        // Nucleotide gel (Gene Bridge): biomass and phosphorite crafted into a mix, then water in the mixer; the mixer
        // is its only source. Phosphorite goes through the material switch (bone meal in vanilla mode).
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, NutrientFluids.NUCLEOTIDE_MIX.get())
                .requires(BioForgeContent.BIOMASS.get())
                .requires(MaterialIngredient.of(MaterialTags.item("gems", FarmsOre.PHOSPHORITE)))
                .unlockedBy("has_biomass", has(BioForgeContent.BIOMASS.get())).save(output);
        medium(registries, output, NutrientFluids.NUCLEOTIDE_MIX.get(), NutrientFluids.GEL_SOURCE.get(), 200, 20,
                "nucleotide_gel");
    }

    private void medium(HolderLookup.Provider registries, RecipeOutput output, Item additive, Fluid medium, int ticks,
            int muPerTick, String name) {
        MachineRecipeBuilder.of(MixerRecipes.TYPE, registries.lookupOrThrow(Registries.ITEM)).input(additive, 1)
                .tankInput(MixerRecipes.WATER, 1000).tankOutput(medium, 1000).energyPerTick(muPerTick).duration(ticks)
                .save(output, MaxtechFarms.id("mixer/" + name));
    }

    /** A fresh mineral specimen of {@code bed}'s living specimen, loading only where beds do not generate. */
    private void starterSpecimen(RecipeOutput output, MineralBed bed, Item first, Item second) {
        Specimen specimen = SamplerItem.specimenOf(BedContent.specimen(bed).get());
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, SpecimenItem.of(specimen))
                .requires(FarmsContent.VIAL.get()).requires(BedContent.CRYSTAL_SEED.get()).requires(first)
                .requires(second).unlockedBy("has_crystal_seed", has(BedContent.CRYSTAL_SEED.get()))
                .save(output.withConditions(MaterialModeCondition.NO_WORLDGEN),
                        MaxtechFarms.id("starter_specimen/" + bed.getSerializedName()));
    }

    /** A vial recipe; the count it makes is the config's ({@code sampler.vialsPerCraft}), so the JSON says 1. */
    private void vial(RecipeOutput output, String metal, TagKey<Item> nugget) {
        RecipeOutput vials = new RecipeOutput() {
            @Override
            public void accept(ResourceLocation id, Recipe<?> recipe, @Nullable AdvancementHolder advancement,
                    ICondition... conditions) {
                output.accept(id, new VialRecipe((ShapelessRecipe) recipe), advancement, conditions);
            }

            @Override
            public Advancement.Builder advancement() {
                return output.advancement();
            }
        };
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, FarmsContent.VIAL.get()).requires(Items.GLASS_BOTTLE)
                .requires(nugget).unlockedBy("has_sampler", has(FarmsContent.SAMPLER.get()))
                .save(vials, MaxtechFarms.MOD_ID + ":vial_from_" + metal + "_nugget");
    }

    /** An upgrade item: four of the tier's metal around the kind's centre ingredient (copper, iron, diamond). */
    private void upgrade(RecipeOutput output, SamplerUpgrades.Kind kind, TagKey<Item> centre) {
        List<TagKey<Item>> metals = List.of(Tags.Items.INGOTS_COPPER, Tags.Items.INGOTS_IRON, Tags.Items.GEMS_DIAMOND);
        for (int tier = 1; tier <= kind.maxTier(); tier++) {
            TagKey<Item> metal = metals.get(tier - 1);
            ShapedRecipeBuilder.shaped(RecipeCategory.MISC, FarmsContent.upgrade(kind, tier).get()).pattern(" M ")
                    .pattern("MCM").pattern(" M ").define('M', metal).define('C', centre)
                    .unlockedBy("has_sampler", has(FarmsContent.SAMPLER.get())).save(output);
        }
    }

    /**
     * A gel vat upgrade: four of the tier's metal (copper, iron, gold, diamond, netherite) and four of the kind's
     * ingredient around a slime ball for tier 1, around the tier below for the others.
     */
    private void vatUpgrade(RecipeOutput output, VatUpgradeItem.Kind kind, TagKey<Item> ingredient) {
        List<TagKey<Item>> metals = List.of(Tags.Items.INGOTS_COPPER, Tags.Items.INGOTS_IRON, Tags.Items.INGOTS_GOLD,
                Tags.Items.GEMS_DIAMOND, Tags.Items.INGOTS_NETHERITE);
        for (int tier = 1; tier <= kind.maxTier(); tier++) {
            ShapedRecipeBuilder recipe = ShapedRecipeBuilder
                    .shaped(RecipeCategory.MISC, FarmsContent.vatUpgrade(kind, tier).get()).pattern("XMX")
                    .pattern("MCM").pattern("XMX").define('M', metals.get(tier - 1)).define('X', ingredient)
                    .unlockedBy("has_vat_cage", has(FarmsContent.VAT_CAGE_ITEM.get()));
            if (tier == 1) {
                recipe.define('C', Tags.Items.SLIME_BALLS);
            } else {
                recipe.define('C', FarmsContent.vatUpgrade(kind, tier - 1).get());
            }
            recipe.save(output);
        }
    }

    private void canister(RecipeOutput output, Item canister, TagKey<Item> material) {
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, canister).pattern(" M ").pattern("MPM").pattern(" M ")
                .define('M', material).define('P', Tags.Items.GLASS_PANES).unlockedBy("has_material", has(material))
                .save(output);
    }
}
