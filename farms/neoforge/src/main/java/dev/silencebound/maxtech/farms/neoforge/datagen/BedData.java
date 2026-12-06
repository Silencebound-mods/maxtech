package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.tags.IntrinsicHolderTagsProvider.IntrinsicTagAppender;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.common.Tags;

/**
 * Datagen for the mineral beds (FM4 item 2): models, names and tags of the crystals, living specimens and the crystal
 * seed. Their loot is in {@link FarmsDataGenerators}, their worldgen in {@link MaterialData}.
 */
final class BedData {
    private BedData() {
    }

    /** Crystals are vanilla's cross turned to face away from their support, like amethyst; specimens a plain cross. */
    static void blockModels(BlockStateProvider states) {
        for (MineralBed bed : MineralBed.values()) {
            for (RegistryEntry<Block, AmethystClusterBlock> crystal : BedContent.crystals(bed)) {
                states.directionalBlock(crystal.get(), cross(states, crystal.get()));
            }
            Block specimen = BedContent.specimen(bed).get();
            states.simpleBlock(specimen, cross(states, specimen));
        }
    }

    private static ModelFile cross(BlockStateProvider states, Block block) {
        String name = name(block);
        return states.models().cross(name, states.modLoc("block/" + name)).renderType("minecraft:cutout");
    }

    /** Crystal and specimen items are flat sprites of their block texture, as vanilla's buds and plants. */
    static void itemModels(ItemModelProvider items) {
        for (MineralBed bed : MineralBed.values()) {
            for (RegistryEntry<Block, AmethystClusterBlock> crystal : BedContent.crystals(bed)) {
                flat(items, crystal.get());
            }
            flat(items, BedContent.specimen(bed).get());
        }
        items.basicItem(BedContent.CRYSTAL_SEED.get());
    }

    private static void flat(ItemModelProvider items, Block block) {
        String name = name(block);
        items.withExistingParent(name, items.mcLoc("item/generated")).texture("layer0", items.modLoc("block/" + name));
    }

    static void translations(BiConsumer<String, String> add) {
        for (MineralBed bed : MineralBed.values()) {
            String crystal = switch (bed) {
                case PHOSPHORITE -> "Phosphorite";
                case CINDERITE -> "Cinderite";
                case VOID_SALT -> "Void Crystal";
            };
            List<String> sizes = List.of("Small " + crystal + " Bud", "Medium " + crystal + " Bud",
                    "Large " + crystal + " Bud", crystal + " Cluster");
            List<RegistryEntry<Block, AmethystClusterBlock>> crystals = BedContent.crystals(bed);
            for (int size = 0; size < crystals.size(); size++) {
                add.accept(crystals.get(size).get().getDescriptionId(), sizes.get(size));
            }
            add.accept(BedContent.specimen(bed).get().getDescriptionId(), switch (bed) {
                case PHOSPHORITE -> "Phosphor Moss";
                case CINDERITE -> "Ember Fungus";
                case VOID_SALT -> "Void Bloom";
            });
        }
        add.accept(BedContent.CRYSTAL_SEED.get().getDescriptionId(), "Crystal Seed");
    }

    /** Buds in {@code c:buds}, clusters in {@code c:clusters}, all crystals mineable with a pickaxe. */
    static void blockTags(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag) {
        for (MineralBed bed : MineralBed.values()) {
            List<RegistryEntry<Block, AmethystClusterBlock>> crystals = BedContent.crystals(bed);
            for (int size = 0; size < crystals.size(); size++) {
                Block crystal = crystals.get(size).get();
                tag.apply(BlockTags.MINEABLE_WITH_PICKAXE).add(crystal);
                tag.apply(size == crystals.size() - 1 ? Tags.Blocks.CLUSTERS : Tags.Blocks.BUDS).add(crystal);
            }
        }
    }

    static void itemTags(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag) {
        for (MineralBed bed : MineralBed.values()) {
            List<RegistryEntry<Block, AmethystClusterBlock>> crystals = BedContent.crystals(bed);
            for (int size = 0; size < crystals.size(); size++) {
                tag.apply(size == crystals.size() - 1 ? Tags.Items.CLUSTERS : Tags.Items.BUDS)
                        .add(crystals.get(size).get().asItem());
            }
        }
    }

    private static String name(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).getPath();
    }
}
