package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** The mineral vat's block, item and block entity (FM4 item 8). */
public final class MineralVatContent {
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);

    public static final RegistryEntry<Block, MineralVatBlock> MINERAL_VAT = BLOCKS.register("mineral_vat",
            (ResourceLocation id) -> new MineralVatBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(1.5F).sound(SoundType.METAL).noOcclusion()));
    public static final RegistryEntry<Item, BlockItem> MINERAL_VAT_ITEM = ITEMS.register("mineral_vat",
            (ResourceLocation id) -> new BlockItem(MINERAL_VAT.get(), new Item.Properties()));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<MineralVatBlockEntity>> MINERAL_VAT_ENTITY = BLOCK_ENTITIES
            .register("mineral_vat",
                    () -> new BlockEntityType<>(MineralVatBlockEntity::new, Set.of(MINERAL_VAT.get()), null));

    private MineralVatContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }
}
