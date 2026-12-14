package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeBlock;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.forge.BioForgeMenu;
import dev.silencebound.maxtech.farms.forge.BioForgeRecipes;
import dev.silencebound.maxtech.farms.forge.BioForgeStatus;
import dev.silencebound.maxtech.farms.material.FarmsOre;
import dev.silencebound.maxtech.farms.material.MaterialTags;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialIngredient;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.data.tags.IntrinsicHolderTagsProvider.IntrinsicTagAppender;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ConfiguredModel;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.common.Tags;

/**
 * Datagen for the bio-forge, biomass, nitrate, the alloys, bioplastic and lab glass (FM4 items 3 and 4): models, names,
 * tags and recipes.
 */
final class BioForgeData {
    /** Organic items biomass is crafted from. */
    private static final int BIOMASS_INPUTS = 4;

    private BioForgeData() {
    }

    // ---- models

    /**
     * The forge faces the player; its front is the casing with the grated mouth, and the lit model adds the fire as a
     * full-bright layer on the front only.
     */
    static void blockModels(BlockStateProvider states) {
        Block forge = BioForgeContent.BIO_FORGE.get();
        BlockModelBuilder idle = forgeModel(states, "bio_forge", false);
        BlockModelBuilder lit = forgeModel(states, "bio_forge_on", true);
        states.getVariantBuilder(forge).forAllStates(
                state -> ConfiguredModel.builder().modelFile(state.getValue(BioForgeBlock.LIT) ? lit : idle)
                        .rotationY(((int) state.getValue(BioForgeBlock.FACING).toYRot() + 180) % 360).build());
        states.simpleBlockItem(forge, idle);
        // Lab glass is a translucent cube; the sprite is mostly clear, so the faces blend rather than cut out.
        Block glass = BioForgeContent.LAB_GLASS.get();
        states.simpleBlockWithItem(glass, states.models().cubeAll("lab_glass", states.modLoc("block/lab_glass"))
                .renderType("minecraft:translucent"));
    }

    private static BlockModelBuilder forgeModel(BlockStateProvider states, String name, boolean lit) {
        BlockModelBuilder model = states.models().getBuilder(name)
                .parent(states.models().getExistingFile(states.mcLoc("block/block")))
                .texture("particle", states.modLoc("block/bio_forge_front"))
                .texture("front", states.modLoc("block/bio_forge_front"))
                .texture("side", states.modLoc("block/bio_forge_side"))
                .texture("top", states.modLoc("block/bio_forge_top"))
                .texture("bottom", states.modLoc("block/bio_forge_bottom"));
        model.element().allFaces((side, face) -> face.texture(switch (side) {
            case NORTH -> "#front";
            case UP -> "#top";
            case DOWN -> "#bottom";
            default -> "#side";
        }).cullface(side)).end();
        if (lit) {
            model.renderType("minecraft:cutout").texture("fire", states.modLoc("block/bio_forge_front_fire"));
            model.element().emissivity(15, 15).face(Direction.NORTH).texture("#fire").cullface(Direction.NORTH).end()
                    .end();
        }
        return model;
    }

    static void itemModels(ItemModelProvider items) {
        for (RegistryEntry<Item, ? extends Item> item : BioForgeContent.items()) {
            // The alloy ingots are tinted vanilla ingots (MetalLooks), written by MaterialData.
            if (!(item.get() instanceof net.minecraft.world.item.BlockItem)
                    && !item.id().getPath().endsWith("_ingot")) {
                items.basicItem(item.get());
            }
        }
    }

    // ---- names

    static void translations(BiConsumer<String, String> add) {
        add.accept("block.maxtech_farms.bio_forge", "Bio-Forge");
        add.accept("container.maxtech_farms.bio_forge", "Bio-Forge");
        add.accept("recipe_category.maxtech_farms.bio_forge", "Bio-Forge");
        add.accept("block.maxtech_farms.lab_glass", "Lab Glass");
        Map<String, String> items = Map.of("biomass", "Biomass", "nitrate_dust", "Nitrate Dust", "bio_bronze_ingot",
                "Bio-Bronze Ingot", "verdant_steel_ingot", "Verdant Steel Ingot", "ember_alloy_ingot",
                "Ember Alloy Ingot", "void_alloy_ingot", "Void Alloy Ingot", "bioplastic", "Bioplastic");
        items.forEach((id, name) -> add.accept("item." + MaxtechFarms.MOD_ID + "." + id, name));
        add.accept(BioForgeMenu.INPUTS_KEY, "Inputs");
        add.accept(BioForgeMenu.BYPRODUCT_KEY, "Byproduct");
        add.accept(BioForgeMenu.FUEL_KEY, "Fuel: %s smelts");
        add.accept(BioForgeMenu.INVENTORY_KEY, "Inventory");
        for (BioForgeStatus status : BioForgeStatus.values()) {
            add.accept(status.translationKey(), switch (status) {
                case IDLE -> "Idle";
                case RUNNING -> "Smelting";
                case NO_RECIPE -> "No recipe for these inputs";
                case NO_FUEL -> "Needs biomass";
                case OUTPUT_FULL -> "Output full";
                case REDSTONE_OFF -> "Off by redstone";
            });
        }
        String config = MaxtechFarms.MOD_ID + ".configuration.bioForge";
        add.accept(config, "Bio-forge");
        add.accept(config + ".smeltTicks", "Smelt time (ticks)");
        add.accept(config + ".smeltTicks.tooltip", "Ticks one bio-forge smelt takes.");
        add.accept(config + ".biomassBurnTicks", "Biomass burn time (ticks)");
        add.accept(config + ".biomassBurnTicks.tooltip", "Ticks one biomass burns as fuel; 800 lasts four smelts.");
    }

    // ---- tags

    static void blockTags(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag) {
        tag.apply(BlockTags.MINEABLE_WITH_PICKAXE).add(BioForgeContent.BIO_FORGE.get());
        tag.apply(Tags.Blocks.GLASS_BLOCKS).add(BioForgeContent.LAB_GLASS.get());
    }

    /** {@code c:ingots/<alloy>} for each alloy and {@code c:dusts/nitrate}, under their parent tags. */
    static void itemTags(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag) {
        for (RegistryEntry<Item, Item> alloy : BioForgeContent.alloys()) {
            TagKey<Item> ingot = BioForgeContent.ingotTag(alloy);
            tag.apply(ingot).add(alloy.get());
            tag.apply(Tags.Items.INGOTS).addTag(ingot);
        }
        tag.apply(BioForgeContent.DUSTS_NITRATE).add(BioForgeContent.NITRATE_DUST.get());
        tag.apply(Tags.Items.DUSTS).addTag(BioForgeContent.DUSTS_NITRATE);
        tag.apply(BioForgeContent.PLASTICS_BIO).add(BioForgeContent.BIOPLASTIC.get());
        tag.apply(BioForgeContent.PLASTICS).addTag(BioForgeContent.PLASTICS_BIO);
        tag.apply(Tags.Items.GLASS_BLOCKS).add(BioForgeContent.LAB_GLASS_ITEM.get());
    }

    // ---- recipes

    /**
     * The forge's recipes ({@link BioForgeRecipes#builtIn}), biomass from four organic items (seeds, crops, fruit,
     * vegetables, berries by {@code c:} tag, mixed as you like), and the forge itself from zinc, a furnace and
     * phosphorite: FM4 materials go into FM4's new blocks. Zinc and phosphorite are material ingredients, so the
     * vanilla material mode takes their stand-ins (copper and bone meal by default).
     */
    static void recipes(RecipeOutput output, HolderLookup.Provider registries) {
        for (Map.Entry<ResourceLocation, MachineRecipe> recipe : BioForgeRecipes
                .builtIn(registries.lookupOrThrow(Registries.ITEM)).entrySet()) {
            output.accept(recipe.getKey(), recipe.getValue(), null);
        }
        Ingredient organic = Ingredient.fromValues(Stream.of(Tags.Items.SEEDS, Tags.Items.CROPS, Tags.Items.FOODS_FRUIT,
                Tags.Items.FOODS_VEGETABLE, Tags.Items.FOODS_BERRY).map(Ingredient.TagValue::new));
        ShapelessRecipeBuilder biomass = ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC,
                BioForgeContent.BIOMASS.get());
        for (int i = 0; i < BIOMASS_INPUTS; i++) {
            biomass.requires(organic);
        }
        biomass.unlockedBy("has_seeds",
                InventoryChangeTrigger.TriggerInstance.hasItems(ItemPredicate.Builder.item().of(Tags.Items.SEEDS)))
                .save(output, MaxtechFarms.id("biomass"));
        TagKey<Item> zinc = MaterialTags.item("ingots", FarmsOre.ZINC);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, BioForgeContent.BIO_FORGE_ITEM.get()).pattern("ZZZ")
                .pattern("ZFZ").pattern("ZPZ").define('Z', MaterialIngredient.of(zinc))
                .define('F', Tags.Items.PLAYER_WORKSTATIONS_FURNACES)
                .define('P', MaterialIngredient.of(MaterialTags.item("gems", FarmsOre.PHOSPHORITE)))
                .unlockedBy("has_zinc",
                        InventoryChangeTrigger.TriggerInstance.hasItems(ItemPredicate.Builder.item().of(zinc)))
                .save(output, MaxtechFarms.id("bio_forge"));
        // One bioplastic sheet turns four plain glass blocks into four lab glass.
        ShapelessRecipeBuilder.shapeless(RecipeCategory.BUILDING_BLOCKS, BioForgeContent.LAB_GLASS_ITEM.get(), 4)
                .requires(BioForgeContent.PLASTICS_BIO).requires(Ingredient.of(Tags.Items.GLASS_BLOCKS_COLORLESS), 4)
                .unlockedBy("has_bioplastic",
                        InventoryChangeTrigger.TriggerInstance
                                .hasItems(ItemPredicate.Builder.item().of(BioForgeContent.PLASTICS_BIO)))
                .save(output, MaxtechFarms.id("lab_glass"));
    }
}
