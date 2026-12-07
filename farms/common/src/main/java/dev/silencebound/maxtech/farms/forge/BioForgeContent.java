package dev.silencebound.maxtech.farms.forge;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/**
 * The bio-forge and its materials (FM4 items 3 and 4): biomass (crafted from organic items), nitrate dust (the
 * byproduct of raw cinderite in the forge), the four alloy ingots, bio-bronze, verdant steel, ember alloy and void
 * alloy, bioplastic (smelted from biomass) and lab glass (bioplastic and glass, crafted).
 */
public final class BioForgeContent {
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);
    private static final List<RegistryEntry<Item, ? extends Item>> ALL_ITEMS = new ArrayList<>();

    /** Light of a burning forge, a furnace's. */
    private static final int LIT_LIGHT = 13;

    public static final RegistryEntry<Block, BioForgeBlock> BIO_FORGE = BLOCKS
            .register("bio_forge",
                    (ResourceLocation id) -> new BioForgeBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                            .strength(3.5F).sound(SoundType.METAL)
                            .lightLevel(state -> state.getValue(BioForgeBlock.LIT) ? LIT_LIGHT : 0)));
    public static final RegistryEntry<Item, BlockItem> BIO_FORGE_ITEM = blockItem("bio_forge", BIO_FORGE);
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<BioForgeBlockEntity>> BIO_FORGE_ENTITY = BLOCK_ENTITIES
            .register("bio_forge",
                    () -> new BlockEntityType<>(BioForgeBlockEntity::new, Set.of(BIO_FORGE.get()), null));

    /** The forge's fuel and flux. */
    public static final RegistryEntry<Item, Item> BIOMASS = item("biomass");
    public static final RegistryEntry<Item, Item> NITRATE_DUST = item("nitrate_dust");
    public static final RegistryEntry<Item, Item> BIO_BRONZE_INGOT = item("bio_bronze_ingot");
    public static final RegistryEntry<Item, Item> VERDANT_STEEL_INGOT = item("verdant_steel_ingot");
    public static final RegistryEntry<Item, Item> EMBER_ALLOY_INGOT = item("ember_alloy_ingot");
    public static final RegistryEntry<Item, Item> VOID_ALLOY_INGOT = item("void_alloy_ingot");

    /** Two biomass smelted in the forge. */
    public static final RegistryEntry<Item, Item> BIOPLASTIC = item("bioplastic");

    /** Clear like glass, with a lab frame: drops nothing without silk touch, as glass does. */
    public static final RegistryEntry<Block, TransparentBlock> LAB_GLASS = BLOCKS.register("lab_glass",
            (ResourceLocation id) -> new TransparentBlock(BlockBehaviour.Properties.of().mapColor(MapColor.NONE)
                    .strength(0.3F).sound(SoundType.GLASS).noOcclusion().isValidSpawn(BioForgeContent::never)
                    .isRedstoneConductor(BioForgeContent::never).isSuffocating(BioForgeContent::never)
                    .isViewBlocking(BioForgeContent::never)));
    public static final RegistryEntry<Item, BlockItem> LAB_GLASS_ITEM = blockItem("lab_glass", LAB_GLASS);

    /** {@code c:plastics/bio}, under {@code c:plastics}. */
    public static final TagKey<Item> PLASTICS_BIO = common("plastics/bio");
    /** {@code c:plastics}. */
    public static final TagKey<Item> PLASTICS = common("plastics");

    /** {@code c:dusts/nitrate}. */
    public static final TagKey<Item> DUSTS_NITRATE = common("dusts/nitrate");

    private BioForgeContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    /** Every item of this class in creative tab order. */
    public static List<RegistryEntry<Item, ? extends Item>> items() {
        return List.copyOf(ALL_ITEMS);
    }

    /** The four alloy ingots, in the order bio-bronze, verdant steel, ember alloy, void alloy. */
    public static List<RegistryEntry<Item, Item>> alloys() {
        return List.of(BIO_BRONZE_INGOT, VERDANT_STEEL_INGOT, EMBER_ALLOY_INGOT, VOID_ALLOY_INGOT);
    }

    /** The item tag {@code c:ingots/<alloy>} of an alloy ingot {@code <alloy>_ingot}. */
    public static TagKey<Item> ingotTag(RegistryEntry<Item, Item> alloy) {
        String path = alloy.id().getPath();
        return common("ingots/" + path.substring(0, path.length() - "_ingot".length()));
    }

    private static boolean never(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    private static boolean never(BlockState state, BlockGetter level, BlockPos pos, EntityType<?> type) {
        return false;
    }

    private static TagKey<Item> common(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    private static RegistryEntry<Item, BlockItem> blockItem(String name, RegistryEntry<Block, ? extends Block> block) {
        RegistryEntry<Item, BlockItem> item = ITEMS.register(name,
                (ResourceLocation id) -> new BlockItem(block.get(), new Item.Properties()));
        ALL_ITEMS.add(item);
        return item;
    }

    private static RegistryEntry<Item, Item> item(String name) {
        RegistryEntry<Item, Item> item = ITEMS.register(name, (ResourceLocation id) -> new Item(new Item.Properties()));
        ALL_ITEMS.add(item);
        return item;
    }
}
