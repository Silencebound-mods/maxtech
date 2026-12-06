package dev.silencebound.maxtech.farms.material;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;

/**
 * Farms' metals and bed ores (FM4 item 1): zinc (stone and deepslate ore), vitrium (deepslate ore only), cinderite
 * (Nether ore only), each with raw material, ingot, nugget and storage block, and the bed ores phosphorite (stone and
 * deepslate) and void salt (end stone), which drop their mineral. Ores and blocks are like vanilla's iron and quartz.
 */
public final class MaterialContent {
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final List<RegistryEntry<Item, ? extends Item>> ALL_ITEMS = new ArrayList<>();
    private static final List<RegistryEntry<Block, ? extends Block>> ORES = new ArrayList<>();

    public static final RegistryEntry<Block, DropExperienceBlock> ZINC_ORE = ore("zinc_ore", stoneOre(),
            ConstantInt.of(0));
    public static final RegistryEntry<Block, DropExperienceBlock> DEEPSLATE_ZINC_ORE = ore("deepslate_zinc_ore",
            deepslateOre(), ConstantInt.of(0));
    public static final RegistryEntry<Item, Item> RAW_ZINC = item("raw_zinc");
    public static final RegistryEntry<Item, Item> ZINC_INGOT = item("zinc_ingot");
    public static final RegistryEntry<Item, Item> ZINC_NUGGET = item("zinc_nugget");
    public static final RegistryEntry<Block, Block> ZINC_BLOCK = metalBlock("zinc_block", MapColor.COLOR_LIGHT_GRAY);

    public static final RegistryEntry<Block, DropExperienceBlock> PHOSPHORITE_ORE = ore("phosphorite_ore", stoneOre(),
            UniformInt.of(0, 2));
    public static final RegistryEntry<Block, DropExperienceBlock> DEEPSLATE_PHOSPHORITE_ORE = ore(
            "deepslate_phosphorite_ore", deepslateOre(), UniformInt.of(0, 2));
    public static final RegistryEntry<Item, Item> PHOSPHORITE = item("phosphorite");

    /** The only ore whose specks glow (its model's overlay is full-bright); it gives off no light. */
    public static final RegistryEntry<Block, DropExperienceBlock> DEEPSLATE_VITRIUM_ORE = ore("deepslate_vitrium_ore",
            deepslateOre(), ConstantInt.of(0));
    public static final RegistryEntry<Item, Item> RAW_VITRIUM = item("raw_vitrium");
    public static final RegistryEntry<Item, Item> VITRIUM_INGOT = item("vitrium_ingot");
    public static final RegistryEntry<Item, Item> VITRIUM_NUGGET = item("vitrium_nugget");
    public static final RegistryEntry<Block, Block> VITRIUM_BLOCK = metalBlock("vitrium_block",
            MapColor.COLOR_LIGHT_GREEN);

    public static final RegistryEntry<Block, DropExperienceBlock> CINDERITE_ORE = ore("cinderite_ore",
            BlockBehaviour.Properties.of().mapColor(MapColor.NETHER).instrument(NoteBlockInstrument.BASEDRUM)
                    .requiresCorrectToolForDrops().strength(3.0F, 3.0F).sound(SoundType.NETHER_ORE),
            ConstantInt.of(0));
    public static final RegistryEntry<Item, Item> RAW_CINDERITE = item("raw_cinderite");
    public static final RegistryEntry<Item, Item> CINDERITE_INGOT = item("cinderite_ingot");
    public static final RegistryEntry<Item, Item> CINDERITE_NUGGET = item("cinderite_nugget");
    public static final RegistryEntry<Block, Block> CINDERITE_BLOCK = metalBlock("cinderite_block",
            MapColor.COLOR_ORANGE);

    public static final RegistryEntry<Block, DropExperienceBlock> VOID_SALT_ORE = ore(
            "void_salt_ore", BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                    .instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(3.0F, 9.0F),
            UniformInt.of(2, 5));
    public static final RegistryEntry<Item, Item> VOID_SALT = item("void_salt");

    private MaterialContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    /** Every item of this class in creative tab order: each ore block's item right after its block's place. */
    public static List<RegistryEntry<Item, ? extends Item>> items() {
        return List.copyOf(ALL_ITEMS);
    }

    /** Every ore block of this class. */
    public static List<RegistryEntry<Block, ? extends Block>> ores() {
        return List.copyOf(ORES);
    }

    /** The storage blocks of the three metals. */
    public static List<RegistryEntry<Block, Block>> storageBlocks() {
        return List.of(ZINC_BLOCK, VITRIUM_BLOCK, CINDERITE_BLOCK);
    }

    private static BlockBehaviour.Properties stoneOre() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.STONE).instrument(NoteBlockInstrument.BASEDRUM)
                .requiresCorrectToolForDrops().strength(3.0F, 3.0F);
    }

    private static BlockBehaviour.Properties deepslateOre() {
        return stoneOre().mapColor(MapColor.DEEPSLATE).strength(4.5F, 3.0F).sound(SoundType.DEEPSLATE);
    }

    private static RegistryEntry<Block, DropExperienceBlock> ore(String name, BlockBehaviour.Properties properties,
            IntProvider experience) {
        RegistryEntry<Block, DropExperienceBlock> block = BLOCKS.register(name,
                (ResourceLocation id) -> new DropExperienceBlock(experience, properties));
        ORES.add(block);
        blockItem(name, block);
        return block;
    }

    private static RegistryEntry<Block, Block> metalBlock(String name, MapColor color) {
        RegistryEntry<Block, Block> block = BLOCKS
                .register(name,
                        (ResourceLocation id) -> new Block(BlockBehaviour.Properties.of().mapColor(color)
                                .instrument(NoteBlockInstrument.IRON_XYLOPHONE).requiresCorrectToolForDrops()
                                .strength(5.0F, 6.0F).sound(SoundType.METAL)));
        blockItem(name, block);
        return block;
    }

    private static void blockItem(String name, RegistryEntry<Block, ? extends Block> block) {
        ALL_ITEMS.add(ITEMS.register(name, (ResourceLocation id) -> new BlockItem(block.get(), new Item.Properties())));
    }

    private static RegistryEntry<Item, Item> item(String name) {
        RegistryEntry<Item, Item> item = ITEMS.register(name, (ResourceLocation id) -> new Item(new Item.Properties()));
        ALL_ITEMS.add(item);
        return item;
    }
}
