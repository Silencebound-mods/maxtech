package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.Set;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * The soil rack's blocks, items and block entities (FM5 item 3a): the soil tray, the rack post, the controller and the
 * decorative catwalk and ladder for tall racks (item 3b).
 */
public final class SoilRackContent {
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);

    private static final Registrar<DataComponentType<?>> COMPONENTS = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.DATA_COMPONENT_TYPE);

    /** A zone tool's rack and zone. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<ZoneToolBinding>> ZONE_TOOL_BINDING = COMPONENTS
            .register("zone_tool", () -> DataComponentType.<ZoneToolBinding>builder().persistent(ZoneToolBinding.CODEC)
                    .networkSynchronized(ZoneToolBinding.STREAM_CODEC).build());
    public static final RegistryEntry<Item, ZoneToolItem> ZONE_TOOL = ITEMS.register("zone_tool",
            (ResourceLocation id) -> new ZoneToolItem(new Item.Properties().stacksTo(1)));
    public static final RegistryEntry<Block, SoilTrayBlock> SOIL_TRAY = BLOCKS.register("soil_tray",
            (ResourceLocation id) -> new SoilTrayBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(1.5F).sound(SoundType.METAL).noOcclusion()));
    public static final RegistryEntry<Item, BlockItem> SOIL_TRAY_ITEM = ITEMS.register("soil_tray",
            (ResourceLocation id) -> new BlockItem(SOIL_TRAY.get(), new Item.Properties()));
    public static final RegistryEntry<Block, RackPostBlock> RACK_POST = BLOCKS.register("rack_post",
            (ResourceLocation id) -> new RackPostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(1.5F).sound(SoundType.METAL).noOcclusion()));
    public static final RegistryEntry<Item, BlockItem> RACK_POST_ITEM = ITEMS.register("rack_post",
            (ResourceLocation id) -> new BlockItem(RACK_POST.get(), new Item.Properties()));
    public static final RegistryEntry<Block, SoilRackControllerBlock> CONTROLLER = BLOCKS
            .register("soil_rack_controller", (ResourceLocation id) -> new SoilRackControllerBlock(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F).sound(SoundType.METAL)));
    public static final RegistryEntry<Item, BlockItem> CONTROLLER_ITEM = ITEMS.register("soil_rack_controller",
            (ResourceLocation id) -> new BlockItem(CONTROLLER.get(), new Item.Properties()));
    public static final RegistryEntry<Block, RackCatwalkBlock> RACK_CATWALK = BLOCKS.register("rack_catwalk",
            (ResourceLocation id) -> new RackCatwalkBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(1.5F).sound(SoundType.METAL).noOcclusion()));
    public static final RegistryEntry<Item, BlockItem> RACK_CATWALK_ITEM = ITEMS.register("rack_catwalk",
            (ResourceLocation id) -> new BlockItem(RACK_CATWALK.get(), new Item.Properties()));
    public static final RegistryEntry<Block, RackLadderBlock> RACK_LADDER = BLOCKS.register("rack_ladder",
            (ResourceLocation id) -> new RackLadderBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(1.5F).sound(SoundType.LADDER).noOcclusion()));
    public static final RegistryEntry<Item, BlockItem> RACK_LADDER_ITEM = ITEMS.register("rack_ladder",
            (ResourceLocation id) -> new BlockItem(RACK_LADDER.get(), new Item.Properties()));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<SoilTrayBlockEntity>> SOIL_TRAY_ENTITY = BLOCK_ENTITIES
            .register("soil_tray",
                    () -> new BlockEntityType<>(SoilTrayBlockEntity::new, Set.of(SOIL_TRAY.get()), null));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<SoilRackControllerBlockEntity>> CONTROLLER_ENTITY = BLOCK_ENTITIES
            .register("soil_rack_controller",
                    () -> new BlockEntityType<>(SoilRackControllerBlockEntity::new, Set.of(CONTROLLER.get()), null));

    private SoilRackContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }
}
