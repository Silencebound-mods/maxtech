package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.FarmsOre;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MaterialTags;
import dev.silencebound.maxtech.farms.material.MaterialWorldgen;
import dev.silencebound.maxtech.farms.material.MetalLooks;
import dev.silencebound.maxtech.farms.material.MineralBed;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.data.recipes.SimpleCookingRecipeBuilder;
import net.minecraft.data.tags.IntrinsicHolderTagsProvider.IntrinsicTagAppender;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.client.model.generators.loaders.ItemLayerModelBuilder;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.BiomeModifiers;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Datagen for Farms' metals and bed ores (FM4 item 1): models, names, tags, recipes and worldgen, the mineral beds'
 * features (item 2) included. The providers call in here; ore loot is in {@link FarmsDataGenerators}.
 */
final class MaterialData {
    /** One biome modifier per dimension. */
    static final ResourceKey<BiomeModifier> OVERWORLD_ORES = modifierKey("overworld_ores");
    static final ResourceKey<BiomeModifier> NETHER_ORES = modifierKey("nether_ores");
    static final ResourceKey<BiomeModifier> END_ORES = modifierKey("end_ores");

    private MaterialData() {
    }

    private static ResourceKey<BiomeModifier> modifierKey(String name) {
        return ResourceKey.create(NeoForgeRegistries.Keys.BIOME_MODIFIERS, MaxtechFarms.id(name));
    }

    // ---- models

    /**
     * Ores are the vanilla host block with a cutout overlay of specks, so resource packs that change stone change the
     * ores too; vitrium's bright specks are a third, full-bright layer. Storage blocks are plain cubes.
     */
    static void blockModels(BlockStateProvider states) {
        ore(states, MaterialContent.ZINC_ORE.get(), "stone", false);
        ore(states, MaterialContent.DEEPSLATE_ZINC_ORE.get(), "deepslate", false);
        ore(states, MaterialContent.PHOSPHORITE_ORE.get(), "stone", false);
        ore(states, MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get(), "deepslate", false);
        ore(states, MaterialContent.DEEPSLATE_VITRIUM_ORE.get(), "deepslate", true);
        ore(states, MaterialContent.CINDERITE_ORE.get(), "netherrack", false);
        ore(states, MaterialContent.VOID_SALT_ORE.get(), "end_stone", false);
        for (var block : MaterialContent.storageBlocks()) {
            states.simpleBlockWithItem(block.get(), states.cubeAll(block.get()));
        }
    }

    private static void ore(BlockStateProvider states, Block block, String host, boolean glow) {
        String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
        boolean deepslate = host.equals("deepslate");
        BlockModelBuilder model = states.models().getBuilder(name)
                .parent(states.models().getExistingFile(states.mcLoc("block/block"))).renderType("minecraft:cutout")
                .texture("particle", states.mcLoc("block/" + host)).texture("side", states.mcLoc("block/" + host))
                .texture("end", states.mcLoc(deepslate ? "block/deepslate_top" : "block/" + host))
                .texture("overlay", states.modLoc("block/" + name + "_overlay"));
        model.element()
                .allFaces((side, face) -> face.texture(side.getAxis().isVertical() ? "#end" : "#side").cullface(side))
                .end();
        model.element().allFaces((side, face) -> face.texture("#overlay").cullface(side)).end();
        if (glow) {
            model.texture("glow", states.modLoc("block/" + name + "_glow"));
            model.element().emissivity(15, 15).allFaces((side, face) -> face.texture("#glow").cullface(side)).end();
        }
        states.simpleBlockWithItem(block, model);
    }

    static void itemModels(ItemModelProvider items) {
        for (var item : List.of(MaterialContent.PHOSPHORITE, MaterialContent.VOID_SALT)) {
            items.basicItem(item.get());
        }
        for (MetalLooks.Look look : MetalLooks.ALL) {
            metalModel(items, look);
        }
    }

    /** A metal: the vanilla texture of its form with the metal's tint on layer 0 (NeoForge's item layers loader). */
    private static void metalModel(ItemModelProvider items, MetalLooks.Look look) {
        items.getBuilder(look.item()).parent(new ModelFile.UncheckedModelFile("minecraft:item/generated"))
                .texture("layer0", look.form().texture()).customLoader(ItemLayerModelBuilder::begin)
                .color(0xFF000000 | look.rgb(), 0);
    }

    // ---- names

    static void translations(BiConsumer<String, String> add) {
        Map<String, String> blocks = Map.ofEntries(Map.entry("zinc_ore", "Zinc Ore"),
                Map.entry("deepslate_zinc_ore", "Deepslate Zinc Ore"), Map.entry("zinc_block", "Block of Zinc"),
                Map.entry("phosphorite_ore", "Phosphorite Ore"),
                Map.entry("deepslate_phosphorite_ore", "Deepslate Phosphorite Ore"),
                Map.entry("deepslate_vitrium_ore", "Deepslate Vitrium Ore"),
                Map.entry("vitrium_block", "Block of Vitrium"), Map.entry("cinderite_ore", "Cinderite Ore"),
                Map.entry("cinderite_block", "Block of Cinderite"), Map.entry("void_salt_ore", "Void Salt Ore"));
        blocks.forEach((id, name) -> add.accept("block." + MaxtechFarms.MOD_ID + "." + id, name));
        Map<String, String> items = Map.ofEntries(Map.entry("raw_zinc", "Raw Zinc"),
                Map.entry("zinc_ingot", "Zinc Ingot"), Map.entry("zinc_nugget", "Zinc Nugget"),
                Map.entry("phosphorite", "Phosphorite"), Map.entry("raw_vitrium", "Raw Vitrium"),
                Map.entry("vitrium_ingot", "Vitrium Ingot"), Map.entry("vitrium_nugget", "Vitrium Nugget"),
                Map.entry("raw_cinderite", "Raw Cinderite"), Map.entry("cinderite_ingot", "Cinderite Ingot"),
                Map.entry("cinderite_nugget", "Cinderite Nugget"), Map.entry("void_salt", "Void Salt"));
        items.forEach((id, name) -> add.accept("item." + MaxtechFarms.MOD_ID + "." + id, name));
        String config = MaxtechFarms.MOD_ID + ".configuration.worldgen";
        add.accept(config, "Ore generation");
        for (FarmsOre ore : FarmsOre.values()) {
            String section = config + "." + ore.configName();
            String name = switch (ore) {
                case ZINC -> "Zinc";
                case PHOSPHORITE -> "Phosphorite";
                case VITRIUM -> "Vitrium";
                case CINDERITE -> "Cinderite";
                case VOID_SALT -> "Void salt";
            };
            add.accept(section, name);
            add.accept(section + ".veinsPerChunk", "Veins per chunk");
            add.accept(section + ".veinsPerChunk.tooltip",
                    "Veins of " + name.toLowerCase(Locale.ROOT) + " per chunk; 0 turns it off. New chunks only.");
            add.accept(section + ".veinSize", "Vein size");
            add.accept(section + ".veinSize.tooltip", "Blocks in one vein, roughly (iron is 9).");
            add.accept(section + ".minY", "Lowest y");
            add.accept(section + ".minY.tooltip", "Lowest height of a vein's centre.");
            add.accept(section + ".maxY", "Highest y");
            add.accept(section + ".maxY.tooltip", "Highest height of a vein's centre.");
            if (ore.bed()) {
                add.accept(section + ".specimenChance", "Living specimen chance");
                add.accept(section + ".specimenChance.tooltip",
                        "Chance that an ore with air above it gets a living specimen. New chunks only.");
                add.accept(section + ".clusterChance", "Crystal chance");
                add.accept(section + ".clusterChance.tooltip",
                        "Chance that an ore next to air gets a crystal on a cave surface nearby. New chunks only.");
            }
        }
    }

    // ---- tags

    /** Block tags: pickaxe and tool tier, {@code c:ores}, {@code c:storage_blocks} and their groups. */
    static void blockTags(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag) {
        for (var ore : MaterialContent.ores()) {
            tag.apply(BlockTags.MINEABLE_WITH_PICKAXE).add(ore.get());
            tag.apply(Tags.Blocks.ORE_RATES_SINGULAR).add(ore.get());
        }
        for (var block : MaterialContent.storageBlocks()) {
            tag.apply(BlockTags.MINEABLE_WITH_PICKAXE).add(block.get());
            tag.apply(BlockTags.NEEDS_STONE_TOOL).add(block.get());
        }
        tag.apply(BlockTags.NEEDS_STONE_TOOL).add(MaterialContent.ZINC_ORE.get(),
                MaterialContent.DEEPSLATE_ZINC_ORE.get(), MaterialContent.PHOSPHORITE_ORE.get(),
                MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get(), MaterialContent.CINDERITE_ORE.get());
        tag.apply(BlockTags.NEEDS_IRON_TOOL).add(MaterialContent.DEEPSLATE_VITRIUM_ORE.get(),
                MaterialContent.VOID_SALT_ORE.get());
        tag.apply(Tags.Blocks.ORES_IN_GROUND_STONE).add(MaterialContent.ZINC_ORE.get(),
                MaterialContent.PHOSPHORITE_ORE.get());
        tag.apply(Tags.Blocks.ORES_IN_GROUND_DEEPSLATE).add(MaterialContent.DEEPSLATE_ZINC_ORE.get(),
                MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get(), MaterialContent.DEEPSLATE_VITRIUM_ORE.get());
        tag.apply(Tags.Blocks.ORES_IN_GROUND_NETHERRACK).add(MaterialContent.CINDERITE_ORE.get());
        oreTag(tag, FarmsOre.ZINC, MaterialContent.ZINC_ORE.get(), MaterialContent.DEEPSLATE_ZINC_ORE.get());
        oreTag(tag, FarmsOre.PHOSPHORITE, MaterialContent.PHOSPHORITE_ORE.get(),
                MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get());
        oreTag(tag, FarmsOre.VITRIUM, MaterialContent.DEEPSLATE_VITRIUM_ORE.get());
        oreTag(tag, FarmsOre.CINDERITE, MaterialContent.CINDERITE_ORE.get());
        oreTag(tag, FarmsOre.VOID_SALT, MaterialContent.VOID_SALT_ORE.get());
        storageTag(tag, FarmsOre.ZINC, MaterialContent.ZINC_BLOCK.get());
        storageTag(tag, FarmsOre.VITRIUM, MaterialContent.VITRIUM_BLOCK.get());
        storageTag(tag, FarmsOre.CINDERITE, MaterialContent.CINDERITE_BLOCK.get());
    }

    private static void oreTag(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag, FarmsOre ore,
            Block... blocks) {
        tag.apply(MaterialTags.block("ores", ore)).add(blocks);
        tag.apply(Tags.Blocks.ORES).addTag(MaterialTags.block("ores", ore));
    }

    private static void storageTag(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag, FarmsOre ore,
            Block block) {
        tag.apply(MaterialTags.block("storage_blocks", ore)).add(block);
        tag.apply(Tags.Blocks.STORAGE_BLOCKS).addTag(MaterialTags.block("storage_blocks", ore));
    }

    /** Item tags: the block tags' items and the materials' own groups. */
    static void itemTags(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag) {
        itemGroup(tag, "ores", Tags.Items.ORES, FarmsOre.ZINC, MaterialContent.ZINC_ORE.get().asItem(),
                MaterialContent.DEEPSLATE_ZINC_ORE.get().asItem());
        itemGroup(tag, "ores", Tags.Items.ORES, FarmsOre.PHOSPHORITE, MaterialContent.PHOSPHORITE_ORE.get().asItem(),
                MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get().asItem());
        itemGroup(tag, "ores", Tags.Items.ORES, FarmsOre.VITRIUM, MaterialContent.DEEPSLATE_VITRIUM_ORE.get().asItem());
        itemGroup(tag, "ores", Tags.Items.ORES, FarmsOre.CINDERITE, MaterialContent.CINDERITE_ORE.get().asItem());
        itemGroup(tag, "ores", Tags.Items.ORES, FarmsOre.VOID_SALT, MaterialContent.VOID_SALT_ORE.get().asItem());
        for (var ore : MaterialContent.ores()) {
            tag.apply(Tags.Items.ORE_RATES_SINGULAR).add(ore.get().asItem());
        }
        tag.apply(Tags.Items.ORES_IN_GROUND_STONE).add(MaterialContent.ZINC_ORE.get().asItem(),
                MaterialContent.PHOSPHORITE_ORE.get().asItem());
        tag.apply(Tags.Items.ORES_IN_GROUND_DEEPSLATE).add(MaterialContent.DEEPSLATE_ZINC_ORE.get().asItem(),
                MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get().asItem(),
                MaterialContent.DEEPSLATE_VITRIUM_ORE.get().asItem());
        tag.apply(Tags.Items.ORES_IN_GROUND_NETHERRACK).add(MaterialContent.CINDERITE_ORE.get().asItem());
        metal(tag, FarmsOre.ZINC, MaterialContent.RAW_ZINC.get(), MaterialContent.ZINC_INGOT.get(),
                MaterialContent.ZINC_NUGGET.get(), MaterialContent.ZINC_BLOCK.get().asItem());
        metal(tag, FarmsOre.VITRIUM, MaterialContent.RAW_VITRIUM.get(), MaterialContent.VITRIUM_INGOT.get(),
                MaterialContent.VITRIUM_NUGGET.get(), MaterialContent.VITRIUM_BLOCK.get().asItem());
        metal(tag, FarmsOre.CINDERITE, MaterialContent.RAW_CINDERITE.get(), MaterialContent.CINDERITE_INGOT.get(),
                MaterialContent.CINDERITE_NUGGET.get(), MaterialContent.CINDERITE_BLOCK.get().asItem());
        itemGroup(tag, "gems", Tags.Items.GEMS, FarmsOre.PHOSPHORITE, MaterialContent.PHOSPHORITE.get());
        itemGroup(tag, "gems", Tags.Items.GEMS, FarmsOre.VOID_SALT, MaterialContent.VOID_SALT.get());
    }

    private static void metal(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag, FarmsOre metal, Item raw,
            Item ingot, Item nugget, Item block) {
        itemGroup(tag, "raw_materials", Tags.Items.RAW_MATERIALS, metal, raw);
        itemGroup(tag, "ingots", Tags.Items.INGOTS, metal, ingot);
        itemGroup(tag, "nuggets", Tags.Items.NUGGETS, metal, nugget);
        itemGroup(tag, "storage_blocks", Tags.Items.STORAGE_BLOCKS, metal, block);
    }

    private static void itemGroup(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag, String group,
            TagKey<Item> parent, FarmsOre material, Item... items) {
        tag.apply(MaterialTags.item(group, material)).add(items);
        tag.apply(parent).addTag(MaterialTags.item(group, material));
    }

    // ---- recipes

    /**
     * Smelting and blasting of raw metal and ores into ingots and bed ores into their mineral, and the nine-to-one
     * packing of nuggets, ingots and blocks. Inputs are Farms' own items, as vanilla's iron recipes are, so another
     * mod's zinc never turns into Farms' zinc by a shared recipe.
     */
    static void recipes(RecipeOutput output) {
        metalRecipes(output, "zinc", MaterialContent.RAW_ZINC.get(), MaterialContent.ZINC_INGOT.get(),
                MaterialContent.ZINC_NUGGET.get(), MaterialContent.ZINC_BLOCK.get(), MaterialContent.ZINC_ORE.get(),
                MaterialContent.DEEPSLATE_ZINC_ORE.get());
        metalRecipes(output, "vitrium", MaterialContent.RAW_VITRIUM.get(), MaterialContent.VITRIUM_INGOT.get(),
                MaterialContent.VITRIUM_NUGGET.get(), MaterialContent.VITRIUM_BLOCK.get(),
                MaterialContent.DEEPSLATE_VITRIUM_ORE.get());
        // Plain smelting of cinderite gives only its ingot; nitrate comes from the bio-forge (FM4 item 3).
        metalRecipes(output, "cinderite", MaterialContent.RAW_CINDERITE.get(), MaterialContent.CINDERITE_INGOT.get(),
                MaterialContent.CINDERITE_NUGGET.get(), MaterialContent.CINDERITE_BLOCK.get(),
                MaterialContent.CINDERITE_ORE.get());
        cook(output, MaterialContent.PHOSPHORITE_ORE.get(), MaterialContent.PHOSPHORITE.get(), 0.2F, "phosphorite");
        cook(output, MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get(), MaterialContent.PHOSPHORITE.get(), 0.2F,
                "phosphorite");
        cook(output, MaterialContent.VOID_SALT_ORE.get(), MaterialContent.VOID_SALT.get(), 0.7F, "void_salt");
    }

    private static void metalRecipes(RecipeOutput output, String metal, Item raw, Item ingot, Item nugget, Block block,
            Block... ores) {
        String group = metal + "_ingot";
        cook(output, raw, ingot, 0.7F, group);
        for (Block ore : ores) {
            cook(output, ore, ingot, 0.7F, group);
        }
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ingot, 9).requires(block)
                .unlockedBy("has_" + metal + "_block", InventoryChangeTrigger.TriggerInstance.hasItems(block))
                .save(output, MaxtechFarms.id(metal + "_ingot_from_" + metal + "_block"));
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, block).define('#', ingot).pattern("###")
                .pattern("###").pattern("###")
                .unlockedBy("has_" + metal + "_ingot", InventoryChangeTrigger.TriggerInstance.hasItems(ingot))
                .save(output, MaxtechFarms.id(metal + "_block"));
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, nugget, 9).requires(ingot)
                .unlockedBy("has_" + metal + "_ingot", InventoryChangeTrigger.TriggerInstance.hasItems(ingot))
                .save(output, MaxtechFarms.id(metal + "_nugget"));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ingot).define('#', nugget).pattern("###").pattern("###")
                .pattern("###")
                .unlockedBy("has_" + metal + "_nugget", InventoryChangeTrigger.TriggerInstance.hasItems(nugget))
                .save(output, MaxtechFarms.id(metal + "_ingot_from_nuggets"));
    }

    private static void cook(RecipeOutput output, ItemLike input, ItemLike result, float xp, String group) {
        String from = BuiltInRegistries.ITEM.getKey(input.asItem()).getPath();
        String to = BuiltInRegistries.ITEM.getKey(result.asItem()).getPath();
        SimpleCookingRecipeBuilder.smelting(Ingredient.of(input), RecipeCategory.MISC, result, xp, 200).group(group)
                .unlockedBy("has_" + from, InventoryChangeTrigger.TriggerInstance.hasItems(input))
                .save(output, MaxtechFarms.id(to + "_from_smelting_" + from));
        SimpleCookingRecipeBuilder.blasting(Ingredient.of(input), RecipeCategory.MISC, result, xp, 100).group(group)
                .unlockedBy("has_" + from, InventoryChangeTrigger.TriggerInstance.hasItems(input))
                .save(output, MaxtechFarms.id(to + "_from_blasting_" + from));
    }

    // ---- worldgen

    static RegistrySetBuilder worldgen(RegistrySetBuilder builder) {
        return builder.add(Registries.CONFIGURED_FEATURE, MaterialData::configuredFeatures)
                .add(Registries.PLACED_FEATURE, MaterialData::placedFeatures)
                .add(NeoForgeRegistries.Keys.BIOME_MODIFIERS, MaterialData::biomeModifiers);
    }

    private static void configuredFeatures(BootstrapContext<ConfiguredFeature<?, ?>> context) {
        for (var feature : MaterialWorldgen.features()) {
            context.register(MaterialWorldgen.configured(feature.get().ore()),
                    new ConfiguredFeature<>(feature.get(), NoneFeatureConfiguration.INSTANCE));
        }
        for (var feature : MaterialWorldgen.beds()) {
            context.register(MaterialWorldgen.configured(feature.get().bed()),
                    new ConfiguredFeature<>(feature.get(), NoneFeatureConfiguration.INSTANCE));
        }
    }

    private static void placedFeatures(BootstrapContext<PlacedFeature> context) {
        for (FarmsOre ore : FarmsOre.values()) {
            context.register(MaterialWorldgen.placed(ore),
                    new PlacedFeature(
                            context.lookup(Registries.CONFIGURED_FEATURE).getOrThrow(MaterialWorldgen.configured(ore)),
                            List.of()));
        }
        for (MineralBed bed : MineralBed.values()) {
            context.register(MaterialWorldgen.placed(bed),
                    new PlacedFeature(
                            context.lookup(Registries.CONFIGURED_FEATURE).getOrThrow(MaterialWorldgen.configured(bed)),
                            List.of()));
        }
    }

    /** Each dimension's ores, then its mineral bed, which decorates the bed ore placed just before it. */
    private static void biomeModifiers(BootstrapContext<BiomeModifier> context) {
        modifier(context, OVERWORLD_ORES, BiomeTags.IS_OVERWORLD, GenerationStep.Decoration.UNDERGROUND_ORES,
                MineralBed.PHOSPHORITE, FarmsOre.ZINC, FarmsOre.PHOSPHORITE, FarmsOre.VITRIUM);
        // Vanilla's nether ores sit in the underground decoration step.
        modifier(context, NETHER_ORES, BiomeTags.IS_NETHER, GenerationStep.Decoration.UNDERGROUND_DECORATION,
                MineralBed.CINDERITE, FarmsOre.CINDERITE);
        modifier(context, END_ORES, BiomeTags.IS_END, GenerationStep.Decoration.UNDERGROUND_ORES, MineralBed.VOID_SALT,
                FarmsOre.VOID_SALT);
    }

    private static void modifier(BootstrapContext<BiomeModifier> context, ResourceKey<BiomeModifier> key,
            TagKey<Biome> biomes, GenerationStep.Decoration step, MineralBed bed, FarmsOre... ores) {
        var placed = context.lookup(Registries.PLACED_FEATURE);
        var features = new ArrayList<Holder<PlacedFeature>>();
        for (FarmsOre ore : ores) {
            features.add(placed.getOrThrow(MaterialWorldgen.placed(ore)));
        }
        features.add(placed.getOrThrow(MaterialWorldgen.placed(bed)));
        context.register(key, new BiomeModifiers.AddFeaturesBiomeModifier(
                context.lookup(Registries.BIOME).getOrThrow(biomes), HolderSet.direct(features), step));
    }
}
