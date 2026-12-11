package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.lab.DropTiers;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.ItemTagsProvider;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.Block;

/** The drops a gel vat rolls only with a player-kill upgrade: skulls and heads. */
final class FarmsItemTagsProvider extends ItemTagsProvider {
    FarmsItemTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries, CompletableFuture.completedFuture(TagsProvider.TagLookup.<Block>empty()),
                MaxtechFarms.MOD_ID, null);
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        // Optional only because datagen does not see vanilla's tags; the tag is always there in game.
        tag(DropTiers.PLAYER_KILL_DROPS).addOptionalTag(ItemTags.SKULLS);
        MaterialData.itemTags(this::tag);
        BedData.itemTags(this::tag);
        BioForgeData.itemTags(this::tag);
        MineralVatData.itemTags(this::tag);
        StallData.itemTags(this::tag);
        BoosterData.itemTags(this::tag);
    }
}
