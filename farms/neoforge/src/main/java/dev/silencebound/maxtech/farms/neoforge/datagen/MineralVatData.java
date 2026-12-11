package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.FarmsOre;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MaterialTags;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.material.CrystalSeedItem;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.mineral.CrystalContent;
import dev.silencebound.maxtech.farms.mineral.MineralCulture;
import dev.silencebound.maxtech.farms.mineral.MineralCultures;
import dev.silencebound.maxtech.farms.mineral.MineralOutput;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlock;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.mineral.MineralPanelLines;
import dev.silencebound.maxtech.farms.mineral.MineralVatMedium;
import dev.silencebound.maxtech.farms.mineral.MineralVatMenu;
import dev.silencebound.maxtech.farms.mineral.MineralVatMineral;
import dev.silencebound.maxtech.farms.mineral.MineralVatNote;
import dev.silencebound.maxtech.farms.mineral.MineralVatTank;
import dev.silencebound.maxtech.farms.mineral.MineralVatStatus;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialIngredient;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.tags.IntrinsicHolderTagsProvider.IntrinsicTagAppender;
import net.minecraft.server.packs.PackType;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.common.Tags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.client.model.generators.loaders.CompositeModelBuilder;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.common.data.JsonCodecProvider;
import org.jspecify.annotations.Nullable;

/**
 * Datagen for the mineral vat (FM4 item 8) and the cultured crystals (FM4 item 9): models, names, tags, recipe and the
 * shipped culture and crystal tables.
 */
final class MineralVatData {
    private MineralVatData() {
    }

    /**
     * The 5A block (mockup FM4 section 5): casing slabs top and bottom, four corner posts, lab glass sides around the
     * gel; the culture inside is drawn by the block entity renderer. The casing is a solid child of a composite model
     * and only the glass and gel are translucent: the selection outline is drawn after the solid layer and before the
     * translucent one, writing depth, so a translucent casing lost its edge pixels to the outline under a targeted vat.
     */
    static void blockModels(BlockStateProvider states) {
        Block vat = MineralVatContent.MINERAL_VAT.get();
        BlockModelBuilder casing = states.models().nested().renderType("minecraft:solid")
                .texture("casing", states.modLoc("block/mineral_vat_casing"))
                .texture("top", states.modLoc("block/mineral_vat_top"));
        box(casing, 0, 0, 0, 16, 3, 16, "#casing", Direction.values());
        box(casing, 0, 13, 0, 16, 16, 16, "#casing", Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST,
                Direction.DOWN);
        casing.element().from(0, 13, 0).to(16, 16, 16).face(Direction.UP).texture("#top").cullface(Direction.UP).end()
                .end();
        for (int x : new int[]{0, 14}) {
            for (int z : new int[]{0, 14}) {
                box(casing, x, 3, z, x + 2, 13, z + 2, "#casing", Direction.values());
            }
        }
        BlockModelBuilder glass = states.models().nested().renderType("minecraft:translucent")
                .texture("glass", states.modLoc("block/lab_glass")).texture("gel", states.modLoc("block/vat_gel"));
        box(glass, 1, 3, 1, 15, 13, 15, "#glass", Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);
        box(glass, 1.6F, 3, 1.6F, 14.4F, 12, 14.4F, "#gel", Direction.NORTH, Direction.SOUTH, Direction.EAST,
                Direction.WEST, Direction.UP);
        BlockModelBuilder model = states.models().getBuilder("mineral_vat")
                .parent(states.models().getExistingFile(states.mcLoc("block/block")))
                .texture("particle", states.modLoc("block/mineral_vat_casing"))
                .customLoader(CompositeModelBuilder::begin).child("casing", casing).child("glass", glass).end();
        states.simpleBlockWithItem(vat, model);
    }

    private static void box(BlockModelBuilder model, float x0, float y0, float z0, float x1, float y1, float z1,
            String texture, Direction... faces) {
        ModelBuilder<BlockModelBuilder>.ElementBuilder element = model.element().from(x0, y0, z0).to(x1, y1, z1);
        for (Direction face : faces) {
            element.face(face).texture(texture).end();
        }
        element.end();
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept("block.maxtech_farms.mineral_vat", "Mineral Vat");
        add.accept(MineralVatMenu.TITLE_KEY, "Mineral Vat");
        add.accept(MineralVatMenu.CULTURE_KEY, "Culture");
        add.accept(MineralVatMenu.CLUSTER_KEY, "Cluster: %s");
        add.accept(MineralVatMenu.CLUSTER_BONUS_KEY, "Yield +%s%%");
        add.accept(MineralVatBlock.REFUSED_KEY, "The mineral vat takes mineral specimens and crystal seeds only");
        for (MineralVatStatus status : MineralVatStatus.values()) {
            add.accept(status.translationKey(), switch (status) {
                case EMPTY -> "No culture";
                case NO_CULTURE -> "No outputs known for this culture";
                case NO_LAB -> "Not connected to a lab hub";
                case LAB_FULL -> "Lab full: over the server's vat limit";
                case REDSTONE_OFF -> "Off by redstone";
                case NEEDS_RESEARCH -> "Needs research:";
                case NO_MEDIUM -> "No medium in the hub";
                case NEEDS_ENRICHED -> "Needs enriched medium or better";
                case NEEDS_ADVANCED -> "Needs advanced medium";
                case BREEDING -> "Paused: a Gene Bridge breeds from it";
                case PAUSED -> "Paused: hub output full";
                case RUNNING -> "Culturing";
                case RUNNING_DRY -> "Running dry (Hardy)";
            });
        }
        for (MineralVatMineral line : MineralVatMineral.values()) {
            add.accept(line.translationKey(), switch (line) {
                case NONE -> "Mineral: none";
                case PHOSPHORITE -> "Mineral: Phosphorite";
                case CINDERITE -> "Mineral: Cinderite";
                case VOID_SALT -> "Mineral: Void Salt";
                case CRYSTAL_SEED -> "Mineral: Crystal Seed";
                case OTHER -> "Mineral: unknown";
            });
        }
        for (MineralVatMedium line : MineralVatMedium.values()) {
            if (line == MineralVatMedium.NONE) {
                add.accept(line.translationKey(), "Medium: none needed");
                continue;
            }
            String seed = switch (line) {
                case SEED_NONE -> "Medium: any";
                case SEED_BASIC -> "Grows dull crystal";
                case SEED_ENRICHED -> "Grows clear crystal";
                case SEED_ADVANCED -> "Grows radiant crystal";
                default -> null;
            };
            if (seed != null) {
                add.accept(line.translationKey(), seed);
                continue;
            }
            String name = line.name().toLowerCase(Locale.ROOT);
            String need = name.substring(0, name.indexOf('_'));
            add.accept(line.translationKey(), "Medium: " + need);
        }
        for (MineralVatNote line : MineralVatNote.values()) {
            add.accept(line.translationKey(), switch (line) {
                case NORMAL -> "Normal rate";
                case BOOSTING -> "Boosting";
                case BOOST_LOCKED -> "Boost needs research";
                case AUTO_LOCKED -> "Auto needs research";
                // The cells are the Minerals tab's Containment II and III (ResearchGameTests checks what grants Nether
                // and End minerals).
                case CELL_ENRICHED -> "Containment II (Minerals)";
                case CELL_ADVANCED -> "Containment III (Minerals)";
            });
        }
        for (MineralVatTank line : MineralVatTank.values()) {
            add.accept(line.translationKey(), switch (line) {
                case NO_HUB -> "Tank: no hub";
                case EMPTY -> "Tank: empty";
                case BASIC, BASIC_LOW -> "Tank: basic";
                case ENRICHED, ENRICHED_LOW -> "Tank: enriched";
                case ADVANCED -> "Tank: advanced";
            });
        }
        add.accept(CrystalContent.DULL_CRYSTAL.get().getDescriptionId(), "Dull Crystal");
        add.accept(CrystalContent.CLEAR_CRYSTAL.get().getDescriptionId(), "Clear Crystal");
        add.accept(CrystalContent.RADIANT_CRYSTAL.get().getDescriptionId(), "Radiant Crystal");
        add.accept(CrystalSeedItem.GROWS_KEY, "Grows in a mineral vat:");
        add.accept(CrystalSeedItem.TIER_KEY + "basic", " Basic medium: Dull Crystal");
        add.accept(CrystalSeedItem.TIER_KEY + "enriched", " Enriched medium: Clear Crystal");
        add.accept(CrystalSeedItem.TIER_KEY + "advanced", " Advanced medium: Radiant Crystal");
        add.accept(MineralPanelLines.STABILITY_KEY, "Stability %s");
        add.accept(MineralPanelLines.ROLLS_KEY, "%s rolls/h");
        String config = MaxtechFarms.MOD_ID + ".configuration.minerals";
        add.accept(config, "Mineral vats");
        add.accept(config + ".cycleTicks", "Cycle (ticks)");
        add.accept(config + ".cycleTicks.tooltip", "Ticks between two cycles of a mineral vat's culture.");
        add.accept(config + ".nutrientPerCycle", "Nutrient per cycle (mB)");
        add.accept(config + ".nutrientPerCycle.tooltip",
                "Nutrient one mineral vat cycle takes from the hub's tank, in mB; scales with batch cards.");
        add.accept(config + ".crystalSuccessPercent", "Crystal seed success (%)");
        add.accept(config + ".crystalSuccessPercent.tooltip",
                "Chance in percent that a crystal seed's cycle in a mineral vat succeeds; fixed, seeds have no stability.");
        add.accept(config + ".muPerCycle", "MU per cycle");
        add.accept(config + ".muPerCycle.tooltip",
                "MU one mineral vat cycle takes from the hub's store; scales with batch cards.");
    }

    static void itemModels(ItemModelProvider items) {
        for (RegistryEntry<Item, Item> crystal : CrystalContent.items()) {
            items.basicItem(crystal.get());
        }
    }

    /** {@code c:gems/<crystal>} for each crystal, all three under {@code c:gems}. */
    static void itemTags(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag) {
        for (MediumTier tier : MediumTier.values()) {
            Item crystal = CrystalContent.of(tier).get();
            tag.apply(CrystalContent.tag(tier)).add(crystal);
            tag.apply(Tags.Items.GEMS).addTag(CrystalContent.tag(tier));
        }
    }

    static void blockTags(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag) {
        tag.apply(BlockTags.MINEABLE_WITH_PICKAXE).add(MineralVatContent.MINERAL_VAT.get());
    }

    /**
     * The vat from FM4 materials (open choice 4): bio-bronze corners, lab glass sides, a crystal seed in the middle and
     * a cauldron below. Bio-bronze is a material ingredient, so the vanilla mode takes copper.
     */
    static void recipes(RecipeOutput output) {
        TagKey<Item> bronze = BioForgeContent.ingotTag(BioForgeContent.BIO_BRONZE_INGOT);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, MineralVatContent.MINERAL_VAT_ITEM.get()).pattern("BGB")
                .pattern("GSG").pattern("BCB").define('B', MaterialIngredient.of(bronze))
                .define('G', BioForgeContent.LAB_GLASS_ITEM.get()).define('S', BedContent.CRYSTAL_SEED.get())
                .define('C', Items.CAULDRON)
                .unlockedBy("has_lab_glass",
                        InventoryChangeTrigger.TriggerInstance
                                .hasItems(ItemPredicate.Builder.item().of(BioForgeContent.LAB_GLASS_ITEM.get())))
                .save(output, MaxtechFarms.id("mineral_vat"));
    }

    /**
     * The shipped culture tables (owner 2026-12-07): phosphorite gives phosphorite and zinc, cinderite raw cinderite
     * and now and then nitrate, void salt void salt and now and then raw vitrium, the latter only after the Minerals
     * tab's Output III (owner 2026-12-07). The numbers are data, so packs tune them per mineral with the outputs.
     */
    static final class CultureProvider extends JsonCodecProvider<MineralCulture> {
        CultureProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries,
                ExistingFileHelper files) {
            super(output, PackOutput.Target.DATA_PACK, MineralCultures.DIRECTORY, PackType.SERVER_DATA,
                    MineralCulture.CODEC, registries, MaxtechFarms.MOD_ID, files);
        }

        @Override
        protected void gather() {
            culture(MineralBed.PHOSPHORITE, MediumTier.BASIC,
                    output(MaterialContent.PHOSPHORITE.get(), 1, 2, 1.0F,
                            MaterialTags.item("gems", FarmsOre.PHOSPHORITE)),
                    output(MaterialContent.RAW_ZINC.get(), 1, 1, 0.5F, MaterialTags.item("ingots", FarmsOre.ZINC)));
            culture(MineralBed.CINDERITE, MediumTier.ENRICHED,
                    output(MaterialContent.RAW_CINDERITE.get(), 1, 2, 1.0F,
                            MaterialTags.item("ingots", FarmsOre.CINDERITE)),
                    output(BioForgeContent.NITRATE_DUST.get(), 1, 1, 0.1F, BioForgeContent.DUSTS_NITRATE));
            culture(MineralBed.VOID_SALT, MediumTier.ADVANCED,
                    output(MaterialContent.VOID_SALT.get(), 1, 2, 1.0F, MaterialTags.item("gems", FarmsOre.VOID_SALT)),
                    new MineralOutput(BuiltInRegistries.ITEM.getKey(MaterialContent.RAW_VITRIUM.get()), 1, 1,
                            Math.round(0.05F * SuccessCurve.CERTAIN), MaterialTags.item("ingots", FarmsOre.VITRIUM),
                            FarmsGates.MINERAL_VITRIUM.unlock()));
            for (MediumTier tier : MediumTier.values()) {
                crystal(tier);
            }
        }

        /**
         * The crystal tables (owner 2026-12-07): a crystal seed grows only the crystal of the tank's tier, one per
         * cycle.
         */
        private void crystal(MediumTier tier) {
            unconditional(MaxtechFarms.id("crystal_" + tier.name().toLowerCase(Locale.ROOT)),
                    new MineralCulture(MineralCultures.CRYSTAL_SEED, tier,
                            List.of(output(CrystalContent.of(tier).get(), 1, 1, 1.0F, null))));
        }

        private void culture(MineralBed bed, MediumTier medium, MineralOutput... outputs) {
            unconditional(MaxtechFarms.id(bed.ore().id()),
                    new MineralCulture(BedContent.specimen(bed).id(), medium, List.of(outputs)));
        }

        private static MineralOutput output(Item item, int min, int max, float chance,
                @Nullable TagKey<Item> standInFor) {
            return new MineralOutput(BuiltInRegistries.ITEM.getKey(item), min, max,
                    Math.round(chance * SuccessCurve.CERTAIN), standInFor);
        }
    }
}
