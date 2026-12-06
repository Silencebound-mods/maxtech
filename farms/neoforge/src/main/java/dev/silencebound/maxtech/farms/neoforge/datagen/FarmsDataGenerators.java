package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchEntries;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootPool;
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
        event.createProvider(FarmsItemTagsProvider::new);
        event.createProvider((output, registries) -> new LootTableProvider(output, Set.of(),
                List.of(new LootTableProvider.SubProviderEntry(BlockLoot::new, LootContextParamSets.BLOCK)),
                registries));
        // The shipped research tree, as entries of the tree's datapack registry.
        event.createDatapackRegistryObjects(
                new RegistrySetBuilder().add(FarmsResearch.TREE.registryKey(), FarmsDataGenerators::research));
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
            // Like the mixer, the bench adds its slots, selection and run in its own getDrops.
            add(FarmsContent.EXPERIMENT_BENCH.get(),
                    LootTable.lootTable().withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                            .add(LootItem.lootTableItem(FarmsContent.EXPERIMENT_BENCH.get()))));
            // A cage block drops itself, plain.
            dropSelf(FarmsContent.VAT_CAGE.get());
            // The controller drops itself; its getDrops adds the vat's settings, and the vat drops its contents.
            dropSelf(FarmsContent.VAT_CONTROLLER.get());
        }

        @Override
        protected Iterable<Block> getKnownBlocks() {
            return List.of(FarmsContent.LAB_HUB.get(), FarmsContent.FLUID_PORT.get(), FarmsContent.MIXER.get(),
                    FarmsContent.EXPERIMENT_BENCH.get(), FarmsContent.VAT_CAGE.get(),
                    FarmsContent.VAT_CONTROLLER.get());
        }
    }
}
