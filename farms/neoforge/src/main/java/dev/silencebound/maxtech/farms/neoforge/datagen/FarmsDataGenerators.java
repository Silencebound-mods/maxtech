package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.breeding.BridgeHalf;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlock;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.stall.BigStallBlock;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchEntries;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.functions.ApplyBonusCount;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;
import net.minecraft.advancements.critereon.StatePropertiesPredicate;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.data.event.GatherDataEvent;

/** Registers Farms' data providers for {@code runData}; output lands in {@code farms/common/src/generated}. */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
final class FarmsDataGenerators {
    private FarmsDataGenerators() {
    }

    @SubscribeEvent
    static void gatherData(GatherDataEvent event) {
        event.createProvider(FarmsLanguageProvider::new);
        FarmsModelProvider.register(event);
        event.createProvider(FarmsBlockTagsProvider::new);
        event.createProvider(FarmsRecipeProvider::new);
        event.createProvider(FarmsFluidTagsProvider::new);
        event.createProvider(FarmsEntityTypeTagsProvider::new);
        event.createProvider(FarmsItemTagsProvider::new);
        event.createProvider((output, registries) -> new LootTableProvider(output, Set.of(),
                List.of(new LootTableProvider.SubProviderEntry(BlockLoot::new, LootContextParamSets.BLOCK)),
                registries));
        // The shipped research tree, as entries of the tree's datapack registry.
        event.createDatapackRegistryObjects(
                MaterialData.worldgen(
                        new RegistrySetBuilder().add(FarmsResearch.TREE.registryKey(), FarmsDataGenerators::research)),
                MaterialSwitchData.worldgenConditions());
        event.createProvider((output, registries) -> new MaterialSwitchData.StandInProvider(output, registries,
                event.getExistingFileHelper()));
        event.createProvider((output, registries) -> new MineralVatData.CultureProvider(output, registries,
                event.getExistingFileHelper()));
        event.createProvider((output, registries) -> new HarvestData.TableProvider(output, registries,
                event.getExistingFileHelper()));
        event.createProvider(AnimalData.ProductProvider::new);
    }

    private static void research(BootstrapContext<ResearchEntry> context) {
        for (Map.Entry<ResourceLocation, ResearchEntry> entry : ResearchEntries.all().entrySet()) {
            context.register(ResourceKey.create(FarmsResearch.TREE.registryKey(), entry.getKey()), entry.getValue());
        }
    }

    /**
     * Blocks drop themselves; the hub adds what it holds in its own {@code getDrops}. The hub has no explosion
     * condition, so like a shulker box an explosion never destroys it or what it holds.
     */
    private static final class BlockLoot extends BlockLootSubProvider {
        /** Chance of a crystal seed from a small, medium and large bud. */
        private static final float[] BUD_SEED_CHANCES = {0.05F, 0.1F, 0.2F};

        BlockLoot(HolderLookup.Provider registries) {
            super(Set.of(), FeatureFlags.DEFAULT_FLAGS, registries);
        }

        @Override
        protected void generate() {
            Block hub = FarmsContent.LAB_HUB.get();
            add(hub, LootTable.lootTable()
                    .withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1)).add(LootItem.lootTableItem(hub))));
            dropSelf(FarmsContent.FLUID_PORT.get());
            // Like the hub, the mixer adds what it holds in its own getDrops.
            add(FarmsContent.MIXER.get(), LootTable.lootTable().withPool(LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1)).add(LootItem.lootTableItem(FarmsContent.MIXER.get()))));
            // Like the mixer, the Gene Bridge adds its slots, gel and run in its own getDrops. A cell's upper half
            // drops
            // nothing, as a door's.
            add(BreedingContent.GENE_BRIDGE.get(),
                    LootTable.lootTable()
                            .withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                                    .add(LootItem.lootTableItem(BreedingContent.GENE_BRIDGE.get())
                                            .when(LootItemBlockStatePropertyCondition
                                                    .hasBlockStateProperties(BreedingContent.GENE_BRIDGE.get())
                                                    .setProperties(StatePropertiesPredicate.Builder.properties()
                                                            .hasProperty(GeneBridgeBlock.HALF, BridgeHalf.UPPER))
                                                    .invert()))));
            // Like the mixer, the bench adds its slots, selection and run in its own getDrops.
            add(FarmsContent.EXPERIMENT_BENCH.get(),
                    LootTable.lootTable().withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                            .add(LootItem.lootTableItem(FarmsContent.EXPERIMENT_BENCH.get()))));
            // Like the mixer, the bio-forge adds its slots, smelt and burning biomass in its own getDrops.
            add(BioForgeContent.BIO_FORGE.get(), LootTable.lootTable().withPool(LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1)).add(LootItem.lootTableItem(BioForgeContent.BIO_FORGE.get()))));
            // Unlike glass, lab glass always drops itself (owner 2026-12-07).
            dropSelf(BioForgeContent.LAB_GLASS.get());
            // Like the mixer, the mineral vat adds its specimen, cards and settings in its own getDrops.
            add(MineralVatContent.MINERAL_VAT.get(),
                    LootTable.lootTable().withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                            .add(LootItem.lootTableItem(MineralVatContent.MINERAL_VAT.get()))));
            // Like the mineral vat, the tray adds its specimen and the controller its cards and rate in getDrops. Only
            // the unit's lower half drops the tray, as a door's.
            add(SoilRackContent.SOIL_TRAY.get(),
                    LootTable.lootTable().withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                            .add(LootItem.lootTableItem(SoilRackContent.SOIL_TRAY.get())
                                    .when(LootItemBlockStatePropertyCondition
                                            .hasBlockStateProperties(SoilRackContent.SOIL_TRAY.get())
                                            .setProperties(StatePropertiesPredicate.Builder.properties()
                                                    .hasProperty(SoilTrayBlock.HALF, DoubleBlockHalf.LOWER))))));
            add(SoilRackContent.CONTROLLER.get(), LootTable.lootTable().withPool(LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1)).add(LootItem.lootTableItem(SoilRackContent.CONTROLLER.get()))));
            // As the tray: the stall's lower front block drops the stall, its getDrops adds the specimen; the
            // controller
            // adds its cards, empties and fluids.
            for (StallBlock stall : List.of(StallContent.STALL.get(), StallContent.BIG_STALL.get())) {
                IntegerProperty depth = stall instanceof BigStallBlock ? StallBlock.BIG_DEPTH : StallBlock.DEPTH;
                IntegerProperty level = stall instanceof BigStallBlock ? StallBlock.BIG_LEVEL : StallBlock.LEVEL;
                StatePropertiesPredicate.Builder own = StatePropertiesPredicate.Builder.properties()
                        .hasProperty(depth, 0).hasProperty(level, 0);
                if (stall instanceof BigStallBlock) {
                    own.hasProperty(StallBlock.SIDE, 0);
                }
                add(stall,
                        LootTable.lootTable()
                                .withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                                        .add(LootItem.lootTableItem(stall).when(LootItemBlockStatePropertyCondition
                                                .hasBlockStateProperties(stall).setProperties(own)))));
            }
            add(StallContent.CONTROLLER.get(), LootTable.lootTable().withPool(LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1)).add(LootItem.lootTableItem(StallContent.CONTROLLER.get()))));
            dropSelf(SoilRackContent.RACK_CATWALK.get());
            dropSelf(SoilRackContent.RACK_LADDER.get());
            // A cage block drops itself, plain.
            dropSelf(FarmsContent.VAT_CAGE.get());
            // The controller drops itself; its getDrops adds the vat's settings, and the vat drops its contents.
            dropSelf(FarmsContent.VAT_CONTROLLER.get());
            // Metal ores drop one raw metal like iron, bed ores one or two of their mineral; fortune adds vanilla's ore
            // bonus to both and silk touch drops the ore.
            add(MaterialContent.ZINC_ORE.get(),
                    createOreDrop(MaterialContent.ZINC_ORE.get(), MaterialContent.RAW_ZINC.get()));
            add(MaterialContent.DEEPSLATE_ZINC_ORE.get(),
                    createOreDrop(MaterialContent.DEEPSLATE_ZINC_ORE.get(), MaterialContent.RAW_ZINC.get()));
            add(MaterialContent.DEEPSLATE_VITRIUM_ORE.get(),
                    createOreDrop(MaterialContent.DEEPSLATE_VITRIUM_ORE.get(), MaterialContent.RAW_VITRIUM.get()));
            add(MaterialContent.CINDERITE_ORE.get(),
                    createOreDrop(MaterialContent.CINDERITE_ORE.get(), MaterialContent.RAW_CINDERITE.get()));
            add(MaterialContent.PHOSPHORITE_ORE.get(),
                    mineralDrop(MaterialContent.PHOSPHORITE_ORE.get(), MaterialContent.PHOSPHORITE.get()));
            add(MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get(),
                    mineralDrop(MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get(), MaterialContent.PHOSPHORITE.get()));
            add(MaterialContent.VOID_SALT_ORE.get(),
                    mineralDrop(MaterialContent.VOID_SALT_ORE.get(), MaterialContent.VOID_SALT.get()));
            for (var block : MaterialContent.storageBlocks()) {
                dropSelf(block.get());
            }
            // Clusters drop a crystal seed (fortune's ore bonus adds more), buds one now and then; silk touch drops
            // the crystal itself. Living specimens drop only with silk touch or shears; they are for sampling.
            for (MineralBed bed : MineralBed.values()) {
                List<RegistryEntry<Block, AmethystClusterBlock>> crystals = BedContent.crystals(bed);
                for (int size = 0; size < crystals.size(); size++) {
                    Block crystal = crystals.get(size).get();
                    add(crystal, size == crystals.size() - 1 ? clusterDrop(crystal) : budDrop(crystal, size));
                }
                Block specimen = BedContent.specimen(bed).get();
                add(specimen, LootTable.lootTable().withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1.0F))
                        .when(HAS_SHEARS.or(hasSilkTouch())).add(LootItem.lootTableItem(specimen))));
            }
        }

        private LootTable.Builder clusterDrop(Block cluster) {
            HolderLookup.RegistryLookup<Enchantment> enchantments = registries.lookupOrThrow(Registries.ENCHANTMENT);
            return createSilkTouchDispatchTable(cluster,
                    applyExplosionDecay(cluster, LootItem.lootTableItem(BedContent.CRYSTAL_SEED.get())
                            .apply(ApplyBonusCount.addOreBonusCount(enchantments.getOrThrow(Enchantments.FORTUNE)))));
        }

        private LootTable.Builder budDrop(Block bud, int size) {
            return createSilkTouchDispatchTable(bud,
                    applyExplosionCondition(bud, LootItem.lootTableItem(BedContent.CRYSTAL_SEED.get())
                            .when(LootItemRandomChanceCondition.randomChance(BUD_SEED_CHANCES[size]))));
        }

        /** One or two of {@code mineral}, plus fortune's ore bonus; the ore itself with silk touch. */
        private LootTable.Builder mineralDrop(Block ore, Item mineral) {
            HolderLookup.RegistryLookup<Enchantment> enchantments = registries.lookupOrThrow(Registries.ENCHANTMENT);
            return createSilkTouchDispatchTable(ore,
                    applyExplosionDecay(ore, LootItem.lootTableItem(mineral)
                            .apply(SetItemCountFunction.setCount(UniformGenerator.between(1.0F, 2.0F)))
                            .apply(ApplyBonusCount.addOreBonusCount(enchantments.getOrThrow(Enchantments.FORTUNE)))));
        }

        @Override
        protected Iterable<Block> getKnownBlocks() {
            List<Block> known = new ArrayList<>(List.of(FarmsContent.LAB_HUB.get(), FarmsContent.FLUID_PORT.get(),
                    FarmsContent.MIXER.get(), BreedingContent.GENE_BRIDGE.get(), FarmsContent.EXPERIMENT_BENCH.get(),
                    FarmsContent.VAT_CAGE.get(), FarmsContent.VAT_CONTROLLER.get(), BioForgeContent.BIO_FORGE.get(),
                    BioForgeContent.LAB_GLASS.get(), MineralVatContent.MINERAL_VAT.get(),
                    SoilRackContent.SOIL_TRAY.get(), SoilRackContent.CONTROLLER.get(),
                    SoilRackContent.RACK_CATWALK.get(), SoilRackContent.RACK_LADDER.get(), StallContent.STALL.get(),
                    StallContent.BIG_STALL.get(), StallContent.CONTROLLER.get()));
            for (var ore : MaterialContent.ores()) {
                known.add(ore.get());
            }
            for (var block : MaterialContent.storageBlocks()) {
                known.add(block.get());
            }
            for (var block : BedContent.blocks()) {
                known.add(block.get());
            }
            return known;
        }
    }
}
