package dev.silencebound.maxtech.storage.neoforge.compat.create;

import dev.silencebound.maxtech.lib.content.BlockEntry;
import dev.silencebound.maxtech.lib.content.BlockLoot;
import dev.silencebound.maxtech.lib.content.BlockModel;
import dev.silencebound.maxtech.lib.content.ConventionTags;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryEntry;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.common.conditions.ModLoadedCondition;

/**
 * The stock link's block, item and block entity type. Registered with or without Create, so a world keeps its links
 * when Create is removed; the recipe loads only with Create, which gives the brass plate.
 */
public final class StockLinkContent {
    /** Create's mod id. */
    public static final String CREATE = "create";
    private static final TagKey<Item> BRASS_PLATES = ItemTags
            .create(ResourceLocation.fromNamespaceAndPath("c", "plates/brass"));

    public static final BlockEntry<StockLinkBlock, BlockItem> STOCK_LINK = ModContent.CONTENT
            .block("network_stock_link", StockLinkBlock::new)
            .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(2.0F, 6.0F).sound(SoundType.METAL)).simpleItem()
            .model(BlockModel.cubeAll(MaxtechStorage.id("block/stock_link/face"))).lang("Network Stock Link")
            .loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE)
            // A chest for the stock, brass for Create's side, I/O processors to drive both.
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.REDSTONE, item).pattern("PBP").pattern("OCO")
                    .pattern("PWP").define('P', MaterialTags.SIGNAL_ALLOY_PLATE).define('B', BRASS_PLATES)
                    .define('C', ConventionTags.CHESTS).define('O', MaterialTags.component("basic_io_processor"))
                    .define('W', MaterialTags.component("insulated_copper_wire"))
                    .unlockedBy("has_io_processor", recipes.has(MaterialTags.component("basic_io_processor")))
                    .save(recipes.output().withConditions(new ModLoadedCondition(CREATE))))
            .creativeTab().register();

    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<StockLinkBlockEntity>> BLOCK_ENTITY = Platform
            .get().registry().registrar(MaxtechStorage.MOD_ID, Registries.BLOCK_ENTITY_TYPE)
            .register("network_stock_link",
                    () -> new BlockEntityType<>(StockLinkBlockEntity::new, Set.of(STOCK_LINK.get()), null));

    private StockLinkContent() {
    }

    /** Loads the class during mod construction so the entries above are queued before registration runs. */
    public static void init() {
    }
}
