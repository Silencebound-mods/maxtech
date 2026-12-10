package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialIngredient;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.specimen.Animals;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallStatus;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.Direction;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.tags.IntrinsicHolderTagsProvider.IntrinsicTagAppender;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ConfiguredModel;
import net.neoforged.neoforge.common.Tags;

/**
 * The stall row's data (FM6 item 3a): placeholder models in the mineral vat's casing until the look (item 3b), names
 * and status lines, tags (the containers the row fills, the animals' medium tiers) and placeholder recipes.
 */
final class StallData {
    private StallData() {
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept("block.maxtech_farms.stall", "Stall");
        add.accept("block.maxtech_farms.stall_row_controller", "Stall Row Controller");
        add.accept(StallBlock.REFUSED_KEY, "The stall takes animal specimens only");
        add.accept(StallRowControllerBlockEntity.ZONE_NAME_KEY, "Zone");
        for (StallStatus status : StallStatus.values()) {
            add.accept(status.translationKey(), switch (status) {
                case EMPTY -> "No animal";
                case NO_ROW -> "Not part of a formed stall row";
                case UNKNOWN_ANIMAL -> "This animal is not in the game";
                case NO_LAB -> "Not connected to a lab hub";
                case LAB_FULL -> "Lab full: over the server's stall limit";
                case NEEDS_RESEARCH -> "Needs research for this animal's medium";
                case NO_MEDIUM -> "No medium in the hub";
                case NEEDS_ENRICHED -> "Needs enriched medium or better";
                case NEEDS_ADVANCED -> "Needs advanced medium";
                case TANK_FULL -> "Paused: the row's tanks are full";
                case PAUSED -> "Paused: hub output full";
                case RUNNING -> "Running";
            });
        }
        for (RackScan.Result result : RackScan.Result.values()) {
            add.accept("gui.maxtech_farms.stall_row.status." + result.name().toLowerCase(Locale.ROOT), switch (result) {
                case FORMED -> "Stall row: %s stalls on %s layers";
                case NOT_LOADED -> "Part of the row is not loaded";
                case TWO_CONTROLLERS -> "More than one controller in this row";
                case TOO_MANY_PLOTS -> "Too many stalls for one row";
                case NO_TRAYS -> "No stall joined to this controller";
                case MISALIGNED -> "Stall layers must be two blocks apart";
                case TOO_MANY_LAYERS -> "Too many stall layers for one row";
            });
        }
        add.accept("message.maxtech_farms.sampler.no_husbandry_upgrade",
                "Animals need the husbandry upgrade: they go in stalls");
    }

    /**
     * Placeholders: the stall's floor with half walls on three sides (open towards its facing) and the roof above, the
     * controller a casing block with the mineral vat's top.
     */
    static void blockModels(BlockStateProvider states) {
        BlockModelBuilder lower = part(states, "stall");
        box(lower, 0, 0, 0, 16, 3, 16);
        box(lower, 0, 3, 14, 16, 10, 16);
        box(lower, 0, 3, 0, 2, 10, 14);
        box(lower, 14, 3, 0, 16, 10, 14);
        BlockModelBuilder upper = part(states, "stall_roof");
        box(upper, 0, 13, 0, 16, 16, 16);
        box(upper, 0, 0, 14, 2, 13, 16);
        box(upper, 14, 0, 14, 16, 13, 16);
        states.getVariantBuilder(StallContent.STALL.get()).forAllStatesExcept(state -> {
            Direction facing = state.getValue(StallBlock.FACING);
            BlockModelBuilder model = state.getValue(StallBlock.HALF) == DoubleBlockHalf.LOWER ? lower : upper;
            return ConfiguredModel.builder().modelFile(model).rotationY(((int) facing.toYRot() + 180) % 360).build();
        }, StallBlock.LAMP);
        states.simpleBlockItem(StallContent.STALL.get(), lower);

        BlockModelBuilder controller = part(states, "stall_row_controller");
        controller.texture("top", states.modLoc("block/mineral_vat_top"));
        controller.element().from(0, 0, 0).to(16, 16, 16)
                .allFaces((face, builder) -> builder.texture(face == Direction.UP ? "#top" : "#casing")).end();
        states.getVariantBuilder(StallContent.CONTROLLER.get())
                .forAllStates(state -> ConfiguredModel.builder().modelFile(controller).build());
        states.simpleBlockItem(StallContent.CONTROLLER.get(), controller);
    }

    private static BlockModelBuilder part(BlockStateProvider states, String name) {
        return states.models().getBuilder(name).parent(states.models().getExistingFile(states.mcLoc("block/block")))
                .texture("particle", states.modLoc("block/mineral_vat_casing"))
                .texture("casing", states.modLoc("block/mineral_vat_casing"));
    }

    private static void box(BlockModelBuilder model, float x0, float y0, float z0, float x1, float y1, float z1) {
        model.element().from(x0, y0, z0).to(x1, y1, z1).allFaces((face, builder) -> builder.texture("#casing")).end();
    }

    static void blockTags(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag) {
        tag.apply(BlockTags.MINEABLE_WITH_PICKAXE).add(StallContent.STALL.get(), StallContent.CONTROLLER.get());
    }

    /** The empties a stall row fills: buckets, glass bottles and bowls; packs add their own containers. */
    static void itemTags(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag) {
        tag.apply(StallContent.CONTAINERS).add(Items.BUCKET, Items.GLASS_BOTTLE, Items.BOWL);
    }

    /** The strider is the vanilla Nether animal; the End has none, so its tag is left to packs. */
    static void entityTags(Function<TagKey<EntityType<?>>, IntrinsicTagAppender<EntityType<?>>> tag) {
        tag.apply(Animals.NETHER_ANIMALS).add(EntityType.STRIDER);
    }

    /**
     * Placeholder recipes until the balance pass: two stalls of bio-bronze around a hay bale, a controller of
     * bio-bronze around lab glass and a stall. Bio-bronze is a material ingredient, so the vanilla mode takes copper.
     */
    static void recipes(RecipeOutput output) {
        TagKey<Item> bronze = BioForgeContent.ingotTag(BioForgeContent.BIO_BRONZE_INGOT);
        Criterion<InventoryChangeTrigger.TriggerInstance> glass = InventoryChangeTrigger.TriggerInstance
                .hasItems(ItemPredicate.Builder.item().of(BioForgeContent.LAB_GLASS_ITEM.get()));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, StallContent.STALL_ITEM.get(), 2).pattern("B B").pattern("BHB")
                .define('H', Tags.Items.STORAGE_BLOCKS_WHEAT).define('B', MaterialIngredient.of(bronze))
                .unlockedBy("has_lab_glass", glass).save(output, MaxtechFarms.id("stall"));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, StallContent.CONTROLLER_ITEM.get()).pattern("BGB")
                .pattern("GSG").pattern("BRB").define('B', MaterialIngredient.of(bronze))
                .define('G', BioForgeContent.LAB_GLASS_ITEM.get()).define('S', StallContent.STALL_ITEM.get())
                .define('R', Tags.Items.DUSTS_REDSTONE).unlockedBy("has_lab_glass", glass)
                .save(output, MaxtechFarms.id("stall_row_controller"));
    }
}
