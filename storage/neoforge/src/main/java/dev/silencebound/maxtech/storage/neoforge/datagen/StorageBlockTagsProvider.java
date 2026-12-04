package dev.silencebound.maxtech.storage.neoforge.datagen;

import dev.silencebound.maxtech.lib.neoforge.datagen.ContentBlockTagsProvider;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.registry.ModContent;
import dev.silencebound.maxtech.storage.tool.setup.SetupCopy;
import dev.silencebound.maxtech.storage.world.WorldContent;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;

/**
 * Storage's block tags beyond what its content declares: the breaker's blacklist, which keeps it off blocks a farm or a
 * structure depends on (budding amethyst, spawners, vaults) and everything withers cannot break either; and the
 * placer's blacklist, empty for packs to fill.
 */
final class StorageBlockTagsProvider extends ContentBlockTagsProvider {
    StorageBlockTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries, ModContent.CONTENT);
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        super.addTags(registries);
        tag(WorldContent.BREAKER_BLACKLIST).addTag(BlockTags.WITHER_IMMUNE).add(Blocks.BUDDING_AMETHYST, Blocks.SPAWNER,
                Blocks.TRIAL_SPAWNER, Blocks.VAULT, Blocks.REINFORCED_DEEPSLATE);
        // Empty: written so packs can add to it.
        tag(WorldContent.PLACER_BLACKLIST);
        // Blueprints: other mods' blocks packs allow (empty), and blocks never copied.
        tag(SetupCopy.ALLOWED);
        tag(SetupCopy.DENIED).add(Blocks.COMMAND_BLOCK, Blocks.CHAIN_COMMAND_BLOCK, Blocks.REPEATING_COMMAND_BLOCK,
                Blocks.STRUCTURE_BLOCK, Blocks.STRUCTURE_VOID, Blocks.JIGSAW, Blocks.BARRIER, Blocks.LIGHT,
                Blocks.BEDROCK, Blocks.SPAWNER, Blocks.TRIAL_SPAWNER, Blocks.VAULT, Blocks.END_PORTAL_FRAME,
                Blocks.REINFORCED_DEEPSLATE, Blocks.BUDDING_AMETHYST);
        // Backpacks have an item handler but are a player's gear, not network storage (optional: Sophisticated
        // Backpacks, by block id).
        var busBlacklist = tag(PortContent.BUS_BLACKLIST);
        for (String backpack : List.of("backpack", "copper_backpack", "iron_backpack", "gold_backpack",
                "diamond_backpack", "netherite_backpack")) {
            busBlacklist.addOptional(ResourceLocation.fromNamespaceAndPath("sophisticatedbackpacks", backpack));
        }
    }
}
