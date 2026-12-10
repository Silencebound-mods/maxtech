package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The stall row's blocks, items and block entities (FM6 item 3a): the stall (which carries its roof), the big stall
 * (item 3e) and the controller.
 */
public final class StallContent {
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);

    /** Empty containers a stall row's input takes for its products to fill (buckets, bottles, bowls). */
    public static final TagKey<Item> CONTAINERS = TagKey.create(Registries.ITEM, MaxtechFarms.id("animal_containers"));

    /** Animals that need the big stall: their vanilla model does not fit the normal one. Packs add their own. */
    public static final TagKey<EntityType<?>> BIG_ANIMALS = TagKey.create(Registries.ENTITY_TYPE,
            MaxtechFarms.id("stall_size/big"));
    /** Animals that fit no stall at their own size: both stalls refuse them. */
    public static final TagKey<EntityType<?>> NO_STALL_ANIMALS = TagKey.create(Registries.ENTITY_TYPE,
            MaxtechFarms.id("stall_size/none"));

    public static final RegistryEntry<Block, StallBlock> STALL = BLOCKS.register("stall",
            (ResourceLocation id) -> new StallBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(1.5F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final RegistryEntry<Item, BlockItem> STALL_ITEM = ITEMS.register("stall",
            (ResourceLocation id) -> new BlockItem(STALL.get(), new Item.Properties()));
    public static final RegistryEntry<Block, BigStallBlock> BIG_STALL = BLOCKS.register("big_stall",
            (ResourceLocation id) -> new BigStallBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(1.5F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final RegistryEntry<Item, BlockItem> BIG_STALL_ITEM = ITEMS.register("big_stall",
            (ResourceLocation id) -> new BlockItem(BIG_STALL.get(), new Item.Properties()));
    public static final RegistryEntry<Block, StallRowControllerBlock> CONTROLLER = BLOCKS
            .register("stall_row_controller", (ResourceLocation id) -> new StallRowControllerBlock(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F).sound(SoundType.METAL)));
    public static final RegistryEntry<Item, BlockItem> CONTROLLER_ITEM = ITEMS.register("stall_row_controller",
            (ResourceLocation id) -> new BlockItem(CONTROLLER.get(), new Item.Properties()));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<StallBlockEntity>> STALL_ENTITY = BLOCK_ENTITIES
            .register("stall",
                    () -> new BlockEntityType<>(StallBlockEntity::new, Set.of(STALL.get(), BIG_STALL.get()), null));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<StallRowControllerBlockEntity>> CONTROLLER_ENTITY = BLOCK_ENTITIES
            .register("stall_row_controller",
                    () -> new BlockEntityType<>(StallRowControllerBlockEntity::new, Set.of(CONTROLLER.get()), null));

    private StallContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }
}
