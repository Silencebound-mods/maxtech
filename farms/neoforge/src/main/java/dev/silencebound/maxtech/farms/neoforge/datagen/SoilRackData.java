package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialIngredient;
import dev.silencebound.maxtech.farms.rack.PlotStatus;
import dev.silencebound.maxtech.farms.rack.RackPanelLines;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import dev.silencebound.maxtech.farms.specimen.Plants;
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
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.common.Tags;

/**
 * The soil rack's data (FM5 item 3a): placeholder models in the mineral vat's casing until the rack's look (item 3b),
 * names and status lines, tags (the plants' medium tiers) and placeholder recipes.
 */
final class SoilRackData {
    private SoilRackData() {
    }

    /** A tray of casing six pixels high, a shelf two pixels thick at the post's top and a casing controller. */
    static void blockModels(BlockStateProvider states) {
        BlockModelBuilder tray = states.models().getBuilder("soil_tray")
                .parent(states.models().getExistingFile(states.mcLoc("block/block")))
                .texture("particle", states.modLoc("block/mineral_vat_casing"))
                .texture("casing", states.modLoc("block/mineral_vat_casing"))
                .texture("soil", states.mcLoc("block/farmland_moist"));
        box(tray, 0, 0, 0, 16, 5, 16, "#casing");
        tray.element().from(1, 5, 1).to(15, 6, 15).face(Direction.UP).texture("#soil").end().end();
        states.simpleBlockWithItem(SoilRackContent.SOIL_TRAY.get(), tray);
        BlockModelBuilder post = states.models().getBuilder("rack_post")
                .parent(states.models().getExistingFile(states.mcLoc("block/block")))
                .texture("particle", states.modLoc("block/mineral_vat_casing"))
                .texture("casing", states.modLoc("block/mineral_vat_casing"));
        box(post, 0, 14, 0, 16, 16, 16, "#casing");
        states.simpleBlockWithItem(SoilRackContent.RACK_POST.get(), post);
        states.simpleBlockWithItem(SoilRackContent.CONTROLLER.get(),
                states.models().cubeBottomTop("soil_rack_controller", states.modLoc("block/mineral_vat_casing"),
                        states.modLoc("block/mineral_vat_casing"), states.modLoc("block/mineral_vat_top")));
    }

    private static void box(BlockModelBuilder model, float x0, float y0, float z0, float x1, float y1, float z1,
            String texture) {
        ModelBuilder<BlockModelBuilder>.ElementBuilder element = model.element().from(x0, y0, z0).to(x1, y1, z1);
        for (Direction face : Direction.values()) {
            element.face(face).texture(texture).end();
        }
        element.end();
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept("block.maxtech_farms.soil_tray", "Soil Tray");
        add.accept("block.maxtech_farms.rack_post", "Rack Post");
        add.accept("block.maxtech_farms.soil_rack_controller", "Soil Rack Controller");
        add.accept(SoilTrayBlock.REFUSED_KEY, "The soil tray takes crop and sapling specimens only");
        for (PlotStatus status : PlotStatus.values()) {
            add.accept(status.translationKey(), switch (status) {
                case EMPTY -> "No crop or sapling";
                case NO_RACK -> "Not part of a formed soil rack";
                case UNSUPPORTED -> "Nothing known to harvest from this plant";
                case NO_LAB -> "Not connected to a lab hub";
                case LAB_FULL -> "Lab full: over the server's plot limit";
                case NEEDS_RESEARCH -> "Needs research for this plant's medium";
                case NO_MEDIUM -> "No medium in the hub";
                case NEEDS_ENRICHED -> "Needs enriched medium or better";
                case NEEDS_ADVANCED -> "Needs advanced medium";
                case PAUSED -> "Paused: hub output full";
                case RUNNING -> "Growing";
            });
        }
        add.accept(RackPanelLines.TITLE_KEY, "Soil rack");
        add.accept(RackPanelLines.PLOTS_KEY, "%s plots, %s layers");
        add.accept(RackPanelLines.COUNTS_KEY, "%s run, %s idle, %s full");
        add.accept(RackPanelLines.NEXT_KEY, "Next harvest %ss");
        add.accept(RackPanelLines.EMPTY_PLOT_KEY, "Soil tray");
        add.accept(RackPanelLines.FULL_KEY, "Full");
        add.accept(RackPanelLines.IDLE_KEY, "Idle");
        for (RackScan.Result result : RackScan.Result.values()) {
            add.accept(result.translationKey(), switch (result) {
                case FORMED -> "Soil rack: %s plots on %s layers";
                case NOT_LOADED -> "Part of the rack is not loaded";
                case TWO_CONTROLLERS -> "More than one controller in this rack";
                case TOO_MANY_PLOTS -> "Too many soil trays for one rack";
                case NO_TRAYS -> "No soil tray joined to this controller";
                case MISALIGNED -> "Tray layers must be two blocks apart";
                case TOO_MANY_LAYERS -> "Too many tray layers for one rack";
            });
        }
    }

    static void blockTags(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag) {
        tag.apply(BlockTags.MINEABLE_WITH_PICKAXE).add(SoilRackContent.SOIL_TRAY.get(), SoilRackContent.RACK_POST.get(),
                SoilRackContent.CONTROLLER.get());
        // Nether wart is the one vanilla Nether crop the botany upgrade samples; chorus is not a crop unless a pack
        // adds
        // it to maxtech_farms:crops, and then it needs advanced medium.
        tag.apply(Plants.NETHER_PLANTS).add(Blocks.NETHER_WART);
        tag.apply(Plants.END_PLANTS).add(Blocks.CHORUS_FLOWER);
    }

    /**
     * Placeholder recipes until the balance pass: a tray of bio-bronze with dirt, posts of bio-bronze, and a controller
     * of bio-bronze around lab glass and a tray. Bio-bronze is a material ingredient, so the vanilla mode takes copper.
     */
    static void recipes(RecipeOutput output) {
        TagKey<Item> bronze = BioForgeContent.ingotTag(BioForgeContent.BIO_BRONZE_INGOT);
        Criterion<InventoryChangeTrigger.TriggerInstance> glass = InventoryChangeTrigger.TriggerInstance
                .hasItems(ItemPredicate.Builder.item().of(BioForgeContent.LAB_GLASS_ITEM.get()));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, SoilRackContent.SOIL_TRAY_ITEM.get(), 2).pattern("DDD")
                .pattern("BBB").define('D', ItemTags.DIRT).define('B', MaterialIngredient.of(bronze))
                .unlockedBy("has_lab_glass", glass).save(output, MaxtechFarms.id("soil_tray"));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, SoilRackContent.RACK_POST_ITEM.get(), 4).pattern("BBB")
                .pattern("B B").define('B', MaterialIngredient.of(bronze)).unlockedBy("has_lab_glass", glass)
                .save(output, MaxtechFarms.id("rack_post"));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, SoilRackContent.CONTROLLER_ITEM.get()).pattern("BGB")
                .pattern("GTG").pattern("BRB").define('B', MaterialIngredient.of(bronze))
                .define('G', BioForgeContent.LAB_GLASS_ITEM.get()).define('T', SoilRackContent.SOIL_TRAY_ITEM.get())
                .define('R', Tags.Items.DUSTS_REDSTONE).unlockedBy("has_lab_glass", glass)
                .save(output, MaxtechFarms.id("soil_rack_controller"));
    }
}
