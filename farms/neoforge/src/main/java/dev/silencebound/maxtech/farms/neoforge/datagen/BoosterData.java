package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.booster.BoosterNote;
import dev.silencebound.maxtech.farms.booster.ClimateNote;
import dev.silencebound.maxtech.farms.booster.CatalystItem;
import dev.silencebound.maxtech.farms.booster.ClimateCardItem;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.forge.BioForgeRecipes;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialIngredient;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeBuilder;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.data.tags.IntrinsicHolderTagsProvider.IntrinsicTagAppender;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.common.Tags;

/**
 * The boosters' data (FM7 items 5a and 5b): names and lines, the item models, the climate card tag and recipe, and the
 * catalysts' bio-forge recipes (owner 2026-12-11, open choice 9a): catalyst I from biomass and a bucket of nucleotide
 * gel (the bucket comes back as the byproduct), II from catalyst I and bio-bronze, III from catalyst II and verdant
 * steel or void alloy. The alloys are material ingredients, so the vanilla material mode takes their stand-ins.
 * Placeholders until the balance pass.
 */
final class BoosterData {
    private BoosterData() {
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept("item." + MaxtechFarms.MOD_ID + ".catalyst_i", "Catalyst I");
        add.accept("item." + MaxtechFarms.MOD_ID + ".catalyst_ii", "Catalyst II");
        add.accept("item." + MaxtechFarms.MOD_ID + ".catalyst_iii", "Catalyst III");
        add.accept(CatalystItem.CHANCE_KEY, "Drops that need a killer: %s%%");
        add.accept(CatalystItem.CYCLES_KEY, "Lasts %s of %s cycles that it opens drops in");
        add.accept(CatalystItem.USAGE_KEY, "Goes in a specimen block's catalyst slot; upgrades keep its wear");
        add.accept(BoosterNote.SLOTS_KEY, "Boosters");
        add.accept(BoosterNote.OPENS.translationKey(), "Catalyst opens killer drops");
        add.accept(BoosterNote.NOTHING.translationKey(), "No drops here for a catalyst");
        add.accept(BoosterNote.CHANCE_KEY, "Killer drops: %s%%");
        add.accept(ClimateNote.LINE_KEY, "Climate: %s");
        for (ClimateNote note : ClimateNote.values()) {
            if (note != ClimateNote.NONE) {
                add.accept(note.translationKey(), "Climate: " + note.english());
            }
        }
        add.accept(BoosterContent.CLIMATE_CARD.get().getDescriptionId(), "Climate Card");
        add.accept(ClimateCardItem.RECORDED_NAME_KEY, "Climate Card: %s");
        add.accept(ClimateCardItem.TAG_KEY, "Recorded: %s");
        add.accept(ClimateCardItem.OPENS_KEY, "Opens drops that need this biome");
        add.accept(ClimateCardItem.BLANK_KEY, "Use to record the biome you stand in");
        add.accept(ClimateCardItem.USAGE_KEY, "Goes in a specimen block's climate slot");
        add.accept(ClimateCardItem.RECORDED_KEY, "Recorded %s");
        add.accept(ClimateCardItem.NO_TAG_KEY, "This biome has no climate tag to record");
        for (String tag : ClimateCardItem.BANDS.keySet()) {
            ResourceLocation id = ResourceLocation.parse(tag);
            add.accept(ClimateCardItem.nameKey(id), ClimateCardItem.fallbackName(id.getPath()));
        }
    }

    static void itemModels(ItemModelProvider items) {
        for (RegistryEntry<Item, CatalystItem> catalyst : BoosterContent.catalysts()) {
            items.basicItem(catalyst.get());
        }
        // The band is a second layer the client tints by the recorded tag.
        items.withExistingParent("climate_card", "item/generated")
                .texture("layer0", MaxtechFarms.id("item/climate_card"))
                .texture("layer1", MaxtechFarms.id("item/climate_card_band"));
    }

    /** The climate card tag: what a climate slot takes. */
    static void itemTags(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag) {
        tag.apply(BoosterContent.CLIMATE_CARDS).add(BoosterContent.CLIMATE_CARD.get());
    }

    static void recipes(RecipeOutput output, HolderLookup.Provider registries) {
        // A placeholder until the balance pass: a compass between paper and copper, in the tool cards' pattern.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, BoosterContent.CLIMATE_CARD.get()).pattern("XMX").pattern("MCM")
                .pattern("XMX").define('X', Tags.Items.INGOTS_COPPER).define('M', Items.PAPER)
                .define('C', Items.COMPASS)
                .unlockedBy("has_compass",
                        InventoryChangeTrigger.TriggerInstance.hasItems(ItemPredicate.Builder.item().of(Items.COMPASS)))
                .save(output, MaxtechFarms.id("climate_card"));
        var items = registries.lookupOrThrow(Registries.ITEM);
        output.accept(MaxtechFarms.id("bio_forge/catalyst_i"),
                MachineRecipeBuilder.of(BioForgeRecipes.TYPE, items).input(BioForgeContent.BIOMASS.get(), 1)
                        .input(NutrientFluids.GEL_BUCKET.get(), 1).output(BoosterContent.CATALYST_I.get(), 1)
                        .output(Items.BUCKET, 1).duration(BioForgeRecipes.DEFAULT_TICKS).build(),
                null);
        output.accept(MaxtechFarms.id("bio_forge/catalyst_ii"),
                MachineRecipeBuilder.of(BioForgeRecipes.TYPE, items).input(BoosterContent.CATALYST_I.get(), 1)
                        .input(MaterialIngredient.of(BioForgeContent.ingotTag(BioForgeContent.BIO_BRONZE_INGOT)), 1)
                        .output(BoosterContent.CATALYST_II.get(), 1).duration(BioForgeRecipes.DEFAULT_TICKS).build(),
                null);
        output.accept(MaxtechFarms.id("bio_forge/catalyst_iii"),
                MachineRecipeBuilder.of(BioForgeRecipes.TYPE, items).input(BoosterContent.CATALYST_II.get(), 1)
                        .input(MaterialIngredient.of(BioForgeContent.ingotTag(BioForgeContent.VOID_ALLOY_INGOT)), 1)
                        .output(BoosterContent.CATALYST_III.get(), 1).duration(BioForgeRecipes.DEFAULT_TICKS).build(),
                null);
        output.accept(MaxtechFarms.id("bio_forge/catalyst_iii_from_verdant_steel"),
                MachineRecipeBuilder.of(BioForgeRecipes.TYPE, items).input(BoosterContent.CATALYST_II.get(), 1)
                        .input(MaterialIngredient.of(BioForgeContent.ingotTag(BioForgeContent.VERDANT_STEEL_INGOT)), 1)
                        .output(BoosterContent.CATALYST_III.get(), 1).duration(BioForgeRecipes.DEFAULT_TICKS).build(),
                null);
    }
}
