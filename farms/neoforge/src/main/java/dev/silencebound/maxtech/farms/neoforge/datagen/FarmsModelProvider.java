package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.lib.neoforge.api.client.conduit.ConduitItemModels;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.ModelProvider;
import net.minecraft.client.data.models.model.ItemModelUtils;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Farms' block states and models: placeholder flat items and plain cubes until the FM8 textures pass, and the lab
 * tube's item as a piece of tube (Lib's {@link ConduitItemModels}). Only the mod's own content; GameTest entries never
 * ship.
 */
final class FarmsModelProvider extends ModelProvider {
    FarmsModelProvider(PackOutput output) {
        super(output, MaxtechFarms.MOD_ID);
    }

    @Override
    protected Stream<? extends Holder<Block>> getKnownBlocks() {
        // The lab tube's block state comes from Lib, which draws every conduit.
        return Stream
                .of(FarmsContent.LAB_HUB.get(), FarmsContent.FLUID_PORT.get(), FarmsContent.MIXER.get(),
                        FarmsContent.GEL_VAT.get(), NutrientFluids.BASIC_BLOCK.get(),
                        NutrientFluids.ENRICHED_BLOCK.get(), NutrientFluids.ADVANCED_BLOCK.get())
                .map(BuiltInRegistries.BLOCK::wrapAsHolder);
    }

    @Override
    protected Stream<? extends Holder<Item>> getKnownItems() {
        return Stream
                .of(Stream.of(FarmsContent.SAMPLER.get(), FarmsContent.SPECIMEN.get(), FarmsContent.LAB_HUB_ITEM.get(),
                        FarmsContent.FLUID_PORT_ITEM.get(), LabTubes.TUBE.item().get(), FarmsContent.MIXER_ITEM.get(),
                        FarmsContent.CANISTER_SMALL.get(), FarmsContent.CANISTER_MEDIUM.get(),
                        FarmsContent.CANISTER_LARGE.get(), NutrientFluids.BASIC_BUCKET.get(),
                        NutrientFluids.ENRICHED_BUCKET.get(), NutrientFluids.ADVANCED_BUCKET.get(),
                        FarmsContent.GEL_VAT_ITEM.get(), FarmsContent.VIAL.get()),
                        Stream.of(SamplerUpgrades.Kind.values())
                                .flatMap(kind -> IntStream.rangeClosed(1, SamplerUpgrades.MAX_TIER)
                                        .mapToObj(tier -> FarmsContent.upgrade(kind, tier).get())))
                .flatMap(items -> items).map(BuiltInRegistries.ITEM::wrapAsHolder);
    }

    @Override
    protected void registerModels(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        blockModels.createTrivialCube(FarmsContent.LAB_HUB.get());
        blockModels.createTrivialCube(FarmsContent.FLUID_PORT.get());
        blockModels.createTrivialCube(FarmsContent.MIXER.get());
        blockModels.createTrivialCube(FarmsContent.GEL_VAT.get());
        blockModels.createParticleOnlyBlock(NutrientFluids.BASIC_BLOCK.get(), Blocks.WATER);
        blockModels.createParticleOnlyBlock(NutrientFluids.ENRICHED_BLOCK.get(), Blocks.WATER);
        blockModels.createParticleOnlyBlock(NutrientFluids.ADVANCED_BLOCK.get(), Blocks.WATER);
        // A straight piece of the tube as the world draws it; Lib's item model definition names this model.
        itemModels.itemModelOutput.accept(LabTubes.TUBE.item().get(),
                ItemModelUtils.plainModel(ConduitItemModels.shell(itemModels, LabTubes.TUBE, LabTubes.LOOK)));
        SamplerModels.generate(itemModels);
        itemModels.generateFlatItem(FarmsContent.SPECIMEN.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(FarmsContent.CANISTER_SMALL.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(FarmsContent.CANISTER_MEDIUM.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(FarmsContent.CANISTER_LARGE.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(NutrientFluids.BASIC_BUCKET.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(NutrientFluids.ENRICHED_BUCKET.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(NutrientFluids.ADVANCED_BUCKET.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(FarmsContent.VIAL.get(), ModelTemplates.FLAT_ITEM);
        for (SamplerUpgrades.Kind kind : SamplerUpgrades.Kind.values()) {
            for (int tier = 1; tier <= SamplerUpgrades.MAX_TIER; tier++) {
                itemModels.generateFlatItem(FarmsContent.upgrade(kind, tier).get(), ModelTemplates.FLAT_ITEM);
            }
        }
    }
}
