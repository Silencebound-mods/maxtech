package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.tags.BlockTags;
import net.neoforged.neoforge.common.data.BlockTagsProvider;

/** Mining tags: the hub, the port, the mixer, the gel vat and the experiment bench need a pickaxe. */
final class FarmsBlockTagsProvider extends BlockTagsProvider {
    FarmsBlockTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries, MaxtechFarms.MOD_ID, null);
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        tag(BlockTags.MINEABLE_WITH_PICKAXE).add(FarmsContent.LAB_HUB.get(), FarmsContent.FLUID_PORT.get(),
                FarmsContent.MIXER.get(), FarmsContent.VAT_CAGE.get(), FarmsContent.VAT_CONTROLLER.get(),
                FarmsContent.EXPERIMENT_BENCH.get());
        MaterialData.blockTags(this::tag);
        BedData.blockTags(this::tag);
        BioForgeData.blockTags(this::tag);
        MineralVatData.blockTags(this::tag);
    }
}
