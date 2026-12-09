package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.harvest.Harvest;
import dev.silencebound.maxtech.farms.harvest.HarvestDrop;
import dev.silencebound.maxtech.farms.harvest.HarvestTable;
import dev.silencebound.maxtech.farms.harvest.HarvestTables;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.common.data.JsonCodecProvider;

/** Datagen for the harvest tables (FM5 item 2): the shipped vanilla tables and the status lines. */
final class HarvestData {
    private HarvestData() {
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept(Harvest.Reason.UNKNOWN_PLANT.translationKey(), "Not supported: not a known plant");
        add.accept(Harvest.Reason.NO_DROPS.translationKey(), "Not supported: this plant drops nothing");
        add.accept(Harvest.Reason.NO_TREE.translationKey(), "Not supported: this sapling's tree cannot be grown");
    }

    /**
     * Tables for the vanilla plants whose own loot is not their harvest (owner 2026-12-09, FM5 open choice 2): what
     * picking or cutting one grown plant gives while it stays planted. Sugar cane and cactus grow three tall and keep
     * their base, bamboo grows 12 to 16 tall, kelp a few blocks in a tray's water, sweet berries and cocoa give what
     * picking or breaking them ripe gives. The numbers are data, so packs tune them per plant.
     */
    static final class TableProvider extends JsonCodecProvider<HarvestTable> {
        TableProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries,
                ExistingFileHelper files) {
            super(output, PackOutput.Target.DATA_PACK, HarvestTables.DIRECTORY, PackType.SERVER_DATA,
                    HarvestTable.CODEC, registries, MaxtechFarms.MOD_ID, files);
        }

        @Override
        protected void gather() {
            table(Blocks.SUGAR_CANE, drop(Items.SUGAR_CANE, 2, 2, 1.0F));
            table(Blocks.CACTUS, drop(Items.CACTUS, 2, 2, 1.0F));
            table(Blocks.BAMBOO, drop(Items.BAMBOO, 11, 15, 1.0F));
            table(Blocks.KELP, drop(Items.KELP, 3, 6, 1.0F));
            table(Blocks.BROWN_MUSHROOM, drop(Items.BROWN_MUSHROOM, 1, 2, 1.0F));
            table(Blocks.RED_MUSHROOM, drop(Items.RED_MUSHROOM, 1, 2, 1.0F));
            table(Blocks.SWEET_BERRY_BUSH, drop(Items.SWEET_BERRIES, 2, 3, 1.0F));
            table(Blocks.COCOA, drop(Items.COCOA_BEANS, 3, 3, 1.0F));
        }

        private void table(Block plant, HarvestDrop... drops) {
            unconditional(MaxtechFarms.id(BuiltInRegistries.BLOCK.getKey(plant).getPath()),
                    new HarvestTable(BuiltInRegistries.BLOCK.getKey(plant), List.of(drops)));
        }

        private static HarvestDrop drop(Item item, int min, int max, float chance) {
            return new HarvestDrop(BuiltInRegistries.ITEM.getKey(item), min, max,
                    Math.round(chance * SuccessCurve.CERTAIN));
        }
    }
}
