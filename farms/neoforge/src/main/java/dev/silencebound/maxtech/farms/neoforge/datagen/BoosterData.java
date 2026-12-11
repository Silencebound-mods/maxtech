package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.booster.BoosterNote;
import dev.silencebound.maxtech.farms.booster.CatalystItem;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.forge.BioForgeRecipes;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialIngredient;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeBuilder;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.tags.IntrinsicHolderTagsProvider.IntrinsicTagAppender;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;

/**
 * The boosters' data (FM7 item 5a): names and lines, the catalysts' item models, the empty climate card tag, and the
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
    }

    static void itemModels(ItemModelProvider items) {
        for (RegistryEntry<Item, CatalystItem> catalyst : BoosterContent.catalysts()) {
            items.basicItem(catalyst.get());
        }
    }

    /** The climate card tag, empty until climate cards come; written so the slot's filter has a tag to read. */
    static void itemTags(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag) {
        tag.apply(BoosterContent.CLIMATE_CARDS).replace(false);
    }

    static void recipes(RecipeOutput output, HolderLookup.Provider registries) {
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
