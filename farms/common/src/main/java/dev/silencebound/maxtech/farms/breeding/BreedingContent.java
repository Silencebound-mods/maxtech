package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** The Gene Bridge's block, item and block entity (FM7 item 3a). */
public final class BreedingContent {
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);

    private static final Registrar<MenuType<?>> MENUS = Registrars.create(MaxtechFarms.MOD_ID, Registries.MENU);

    public static final RegistryEntry<Block, GeneBridgeBlock> GENE_BRIDGE = BLOCKS.register("gene_bridge",
            (ResourceLocation id) -> new GeneBridgeBlock(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F).sound(SoundType.METAL)));
    public static final RegistryEntry<Item, BlockItem> GENE_BRIDGE_ITEM = ITEMS.register("gene_bridge",
            (ResourceLocation id) -> new BlockItem(GENE_BRIDGE.get(), new Item.Properties()));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<GeneBridgeBlockEntity>> GENE_BRIDGE_ENTITY = BLOCK_ENTITIES
            .register("gene_bridge",
                    () -> new BlockEntityType<>(GeneBridgeBlockEntity::new, Set.of(GENE_BRIDGE.get()), null));
    public static final RegistryEntry<MenuType<?>, MenuType<GeneBridgeMenu>> GENE_BRIDGE_MENU = MENUS
            .register("gene_bridge", () -> new MenuType<>(GeneBridgeMenu::new, FeatureFlags.VANILLA_SET));

    private BreedingContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }
}
