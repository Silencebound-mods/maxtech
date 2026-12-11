package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlock;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.vat.VatCageBlock;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.neoforge.api.client.conduit.ConduitItemModels;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.world.level.block.Block;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ConfiguredModel;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.client.model.generators.CustomLoaderBuilder;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.data.event.GatherDataEvent;

/**
 * Farms' block states and models: placeholder flat items and plain cubes until the FM8 textures pass, and the lab
 * tube's item as a piece of tube (Lib's {@link ConduitItemModels}). Only the mod's own content; GameTest entries never
 * ship.
 * <p>
 * Two providers, block states and item models, registered by {@link #register}.
 */
final class FarmsModelProvider {
    private FarmsModelProvider() {
    }

    /** Adds both providers to the data run. */
    static void register(GatherDataEvent event) {
        ExistingFileHelper files = event.getExistingFileHelper();
        event.createProvider(output -> new BlockStates(output, files));
        event.createProvider(output -> new ItemModels(output, files));
    }

    private static final class BlockStates extends BlockStateProvider {
        BlockStates(PackOutput output, ExistingFileHelper files) {
            super(output, MaxtechFarms.MOD_ID, files);
        }

        @Override
        protected void registerStatesAndModels() {
            // The lab tube's block state comes from Lib, which draws every conduit.
            cube(FarmsContent.LAB_HUB.get());
            cube(FarmsContent.FLUID_PORT.get());
            cube(FarmsContent.MIXER.get());
            // Placeholder until FM7 item 3b's windows and helix; a cell's upper half (FM7 item 4) has its own
            // placeholder.
            Block bridge = BreedingContent.GENE_BRIDGE.get();
            ModelFile bridgeModel = cubeAll(bridge);
            ModelFile bridgeTop = models().cubeAll("gene_bridge_top", blockTexture(bridge));
            getVariantBuilder(bridge).forAllStates(state -> ConfiguredModel.builder()
                    .modelFile(GeneBridgeBlock.isUpper(state) ? bridgeTop : bridgeModel).build());
            simpleBlockItem(bridge, bridgeModel);
            // Concept placeholder: casing sides with vial slots, a screen front and a window on top.
            Block bench = FarmsContent.EXPERIMENT_BENCH.get();
            BlockModelBuilder benchModel = models().orientable("experiment_bench",
                    modLoc("block/experiment_bench_side"), modLoc("block/experiment_bench_front"),
                    modLoc("block/experiment_bench_top"));
            horizontalBlock(bench, benchModel);
            simpleBlockItem(bench, benchModel);
            // The cage on Lib's connected-texture model: bars on the cage's outer edges only.
            BlockModelBuilder cage = models().getBuilder("vat_cage")
                    .parent(models().getExistingFile(mcLoc("block/block")))
                    .texture("particle", modLoc("block/vat_cage")).texture("frames", modLoc("block/vat_cage"))
                    .customLoader(Connected::new).end();
            // A formed vat's cage blocks (bare) draw no frame: the glass is clear and the vat's 3D bars mark the edges.
            BlockModelBuilder bare = models().getBuilder("vat_cage_bare")
                    .parent(models().getExistingFile(mcLoc("block/block")))
                    .texture("particle", modLoc("block/vat_cage"));
            getVariantBuilder(FarmsContent.VAT_CAGE.get()).partialState().with(VatCageBlock.BARE, false).modelForState()
                    .modelFile(cage).addModel().partialState().with(VatCageBlock.BARE, true).modelForState()
                    .modelFile(bare).addModel();
            simpleBlockItem(FarmsContent.VAT_CAGE.get(), cage);
            // The controller (1A): a flush panel three pixels deep on the cell's north side, the screen on its face;
            // the rest of the cell is the vat's inside. The renderer adds the lit icon and status light.
            BlockModelBuilder controller = models().getBuilder("vat_controller")
                    .parent(models().getExistingFile(mcLoc("block/block")))
                    .texture("particle", modLoc("block/vat_controller_side"))
                    .texture("front", modLoc("block/vat_controller_front"))
                    .texture("side", modLoc("block/vat_controller_side")).element().from(0, 0, 0).to(16, 16, 3)
                    .allFaces((side, face) -> {
                        face.texture(side == Direction.NORTH ? "#front" : "#side");
                        if (side == Direction.NORTH) {
                            face.cullface(Direction.NORTH);
                        }
                    }).end();
            horizontalBlock(FarmsContent.VAT_CONTROLLER.get(), controller);
            simpleBlockItem(FarmsContent.VAT_CONTROLLER.get(), controller);
            // Particle-only blocks: a fluid block draws nothing of its own, its particle is water's.
            fluid(NutrientFluids.BASIC_BLOCK.get());
            fluid(NutrientFluids.ENRICHED_BLOCK.get());
            fluid(NutrientFluids.ADVANCED_BLOCK.get());
            fluid(NutrientFluids.GEL.block().get());
            MaterialData.blockModels(this);
            BedData.blockModels(this);
            BioForgeData.blockModels(this);
            MineralVatData.blockModels(this);
            SoilRackData.blockModels(this);
            StallData.blockModels(this);
        }

        private void fluid(Block fluid) {
            simpleBlock(fluid, models().getBuilder(BuiltInRegistries.BLOCK.getKey(fluid).getPath()).texture("particle",
                    mcLoc("block/water_still")));
        }

        private void cube(Block block) {
            simpleBlockWithItem(block, cubeAll(block));
        }
    }

    /** The loader entry {@code "loader": "maxtech_lib:connected"}; the model's {@code frames} names the sprites. */
    private static final class Connected extends CustomLoaderBuilder<BlockModelBuilder> {
        Connected(BlockModelBuilder parent, ExistingFileHelper files) {
            super(ResourceLocation.fromNamespaceAndPath("maxtech_lib", "connected"), parent, files, false);
        }
    }

    private static final class ItemModels extends ItemModelProvider {
        ItemModels(PackOutput output, ExistingFileHelper files) {
            super(output, MaxtechFarms.MOD_ID, files);
        }

        @Override
        protected void registerModels() {
            // A straight piece of the tube as the world draws it.
            ConduitItemModels.shell(this, LabTubes.TUBE, LabTubes.LOOK);
            SamplerModels.generate(this);
            basicItem(FarmsContent.SPECIMEN.get());
            MaterialData.itemModels(this);
            BedData.itemModels(this);
            BioForgeData.itemModels(this);
            MineralVatData.itemModels(this);
            AnimalData.itemModels(this);
            BoosterData.itemModels(this);
            basicItem(SoilRackContent.ZONE_TOOL.get());
            basicItem(FarmsContent.CANISTER_SMALL.get());
            basicItem(FarmsContent.CANISTER_MEDIUM.get());
            basicItem(FarmsContent.CANISTER_LARGE.get());
            basicItem(NutrientFluids.BASIC_BUCKET.get());
            basicItem(NutrientFluids.ENRICHED_BUCKET.get());
            basicItem(NutrientFluids.ADVANCED_BUCKET.get());
            basicItem(NutrientFluids.GEL_BUCKET.get());
            basicItem(NutrientFluids.NUCLEOTIDE_MIX.get());
            basicItem(FarmsContent.VIAL.get());
            for (SamplerUpgrades.Kind kind : SamplerUpgrades.Kind.values()) {
                for (int tier = 1; tier <= kind.maxTier(); tier++) {
                    basicItem(FarmsContent.upgrade(kind, tier).get());
                }
            }
            for (VatUpgradeItem.Kind kind : VatUpgradeItem.Kind.values()) {
                for (int tier = 1; tier <= kind.maxTier(); tier++) {
                    basicItem(FarmsContent.vatUpgrade(kind, tier).get());
                }
            }
        }
    }
}
