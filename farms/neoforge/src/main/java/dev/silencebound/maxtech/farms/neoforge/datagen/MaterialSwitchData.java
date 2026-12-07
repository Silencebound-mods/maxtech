package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.FarmsOre;
import dev.silencebound.maxtech.farms.material.MaterialMode;
import dev.silencebound.maxtech.farms.material.MaterialSwitch;
import dev.silencebound.maxtech.farms.material.MaterialTags;
import dev.silencebound.maxtech.farms.material.StandIn;
import dev.silencebound.maxtech.farms.material.StandIns;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialModeCondition;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.common.data.JsonCodecProvider;
import org.jspecify.annotations.Nullable;

/**
 * Datagen for the material switch (FM4 item 5): the condition on recipes whose result {@code vanilla} turns off and on
 * the biome modifiers, the crafted crystal seed, the default vanilla stand-ins and the config's names.
 */
final class MaterialSwitchData {
    private MaterialSwitchData() {
    }

    /**
     * {@code output} that gives every recipe whose result {@code vanilla} turns off
     * ({@link MaterialSwitch#vanillaOff()}) the condition {@link MaterialModeCondition#FARMS_MATERIALS}, so later
     * recipes follow the switch without naming it.
     */
    static RecipeOutput gate(RecipeOutput output, HolderLookup.Provider registries) {
        return new RecipeOutput() {
            @Override
            public void accept(ResourceLocation id, Recipe<?> recipe, @Nullable AdvancementHolder advancement,
                    ICondition... conditions) {
                ItemStack result = recipe.getResultItem(registries);
                if (!result.isEmpty() && MaterialSwitch.turnedOff(result.getItem(), MaterialMode.VANILLA)) {
                    ICondition[] gated = Arrays.copyOf(conditions, conditions.length + 1);
                    gated[conditions.length] = MaterialModeCondition.FARMS_MATERIALS;
                    output.accept(id, recipe, advancement, gated);
                } else {
                    output.accept(id, recipe, advancement, conditions);
                }
            }

            @Override
            public Advancement.Builder advancement() {
                return output.advancement();
            }
        };
    }

    /** The biome modifiers load only while Farms' worldgen runs ({@code full}). */
    static Map<ResourceKey<?>, List<ICondition>> worldgenConditions() {
        List<ICondition> worldgen = List.of(MaterialModeCondition.WORLDGEN);
        return Map.of(MaterialData.OVERWORLD_ORES, worldgen, MaterialData.NETHER_ORES, worldgen, MaterialData.END_ORES,
                worldgen);
    }

    /**
     * The crafted crystal seed, an amethyst shard and biomass, in every mode: the route without worldgen for
     * {@code light} and {@code vanilla}, and a way past the beds in {@code full}.
     */
    static void recipes(RecipeOutput output) {
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, BedContent.CRYSTAL_SEED.get())
                .requires(Tags.Items.GEMS_AMETHYST).requires(BioForgeContent.BIOMASS.get())
                .unlockedBy("has_biomass",
                        InventoryChangeTrigger.TriggerInstance
                                .hasItems(ItemPredicate.Builder.item().of(BioForgeContent.BIOMASS.get())))
                .save(output, MaxtechFarms.id("crystal_seed"));
    }

    static void translations(BiConsumer<String, String> add) {
        String config = MaxtechFarms.MOD_ID + ".configuration.materials";
        add.accept(config, "Materials");
        add.accept(config + ".mode", "Material mode");
        add.accept(config + ".mode.tooltip", "Which of Farms' materials the game uses; restart to apply. full: ores"
                + " and mineral beds in the world, Farms' metals, minerals and alloys, every recipe. light: the same"
                + " materials, but no world generation; crystal seeds come from a recipe. vanilla: no world generation"
                + " and none of Farms' minerals and alloys; recipes that use them take a vanilla stand-in"
                + " (data/<namespace>/maxtech_farms/stand_ins).");
    }

    /** The default stand-ins (owner 2026-12-07), one file per material. */
    static final class StandInProvider extends JsonCodecProvider<StandIn> {
        StandInProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries,
                ExistingFileHelper files) {
            super(output, PackOutput.Target.DATA_PACK, StandIns.DIRECTORY, PackType.SERVER_DATA, StandIn.CODEC,
                    registries, MaxtechFarms.MOD_ID, files);
        }

        @Override
        protected void gather() {
            tag(FarmsOre.ZINC.id(), MaterialTags.item("ingots", FarmsOre.ZINC), Tags.Items.INGOTS_COPPER);
            tag(FarmsOre.CINDERITE.id(), MaterialTags.item("ingots", FarmsOre.CINDERITE), Tags.Items.GEMS_QUARTZ);
            tag(FarmsOre.VITRIUM.id(), MaterialTags.item("ingots", FarmsOre.VITRIUM), Tags.Items.GEMS_AMETHYST);
            item(FarmsOre.PHOSPHORITE.id(), MaterialTags.item("gems", FarmsOre.PHOSPHORITE), Items.BONE_MEAL);
            item(FarmsOre.VOID_SALT.id(), MaterialTags.item("gems", FarmsOre.VOID_SALT), Items.CHORUS_FRUIT);
            item("nitrate", BioForgeContent.DUSTS_NITRATE, Items.GUNPOWDER);
            List<TagKey<Item>> alloyStandIns = List.of(Tags.Items.INGOTS_COPPER, Tags.Items.INGOTS_IRON,
                    Tags.Items.INGOTS_GOLD, Tags.Items.GEMS_DIAMOND);
            for (int i = 0; i < alloyStandIns.size(); i++) {
                var alloy = BioForgeContent.alloys().get(i);
                String path = alloy.id().getPath();
                tag(path.substring(0, path.length() - "_ingot".length()), BioForgeContent.ingotTag(alloy),
                        alloyStandIns.get(i));
            }
        }

        private void tag(String name, TagKey<Item> replaces, TagKey<Item> standIn) {
            unconditional(MaxtechFarms.id(name), StandIn.tag(replaces, standIn));
        }

        private void item(String name, TagKey<Item> replaces, Item standIn) {
            unconditional(MaxtechFarms.id(name), StandIn.item(replaces, BuiltInRegistries.ITEM.getKey(standIn)));
        }
    }
}
