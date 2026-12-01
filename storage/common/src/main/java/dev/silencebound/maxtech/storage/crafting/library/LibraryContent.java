package dev.silencebound.maxtech.storage.crafting.library;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.BlockEntry;
import dev.silencebound.maxtech.lib.content.BlockLoot;
import dev.silencebound.maxtech.lib.content.BlockModel;
import dev.silencebound.maxtech.lib.content.ContentRecipe;
import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The Recipe Library (recipe book PR 3): its core and shelf blocks with their block entity types, the four tiers of
 * recipe memory, the shelf's menu, texts and recipes. Both blocks draw Lib's connected-texture model
 * ({@code models/block/recipe_library_*}, written by Storage's datagen).
 */
public final class LibraryContent {
    private static final TagKey<Item> BOOKSHELVES = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "bookshelves"));
    private static final String[] ROMAN = {"I", "II", "III", "IV"};

    public static final BlockEntry<LibraryCoreBlock, BlockItem> CORE = ModContent.CONTENT
            .block("recipe_library_core", LibraryCoreBlock::new)
            .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(3.0F, 6.0F).sound(SoundType.METAL)
                    .pushReaction(PushReaction.BLOCK))
            .simpleItem().model(BlockModel.existing(MaxtechStorage.id("block/recipe_library_core")))
            .lang("Recipe Library Core").loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("PLP").pattern("MBM")
                    .pattern("PLP").define('P', MaterialTags.SIGNAL_ALLOY_PLATE)
                    .define('L', MaterialTags.component("basic_logic_processor"))
                    .define('M', MaterialTags.component("basic_memory_processor")).define('B', BOOKSHELVES)
                    .unlockedBy("has_memory_processor", recipes.has(MaterialTags.component("basic_memory_processor")))
                    .save(recipes.output()))
            .creativeTab().register();

    public static final BlockEntry<LibraryShelfBlock, BlockItem> SHELF = ModContent.CONTENT
            .block("recipe_library_shelf", LibraryShelfBlock::new)
            .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(3.0F, 6.0F).sound(SoundType.METAL)
                    .pushReaction(PushReaction.BLOCK))
            .simpleItem().model(BlockModel.existing(MaxtechStorage.id("block/recipe_library_shelf")))
            .lang("Recipe Library Shelf").loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("PWP").pattern("WBW")
                    .pattern("PWP").define('P', MaterialTags.SIGNAL_ALLOY_PLATE)
                    .define('W', MaterialTags.component("insulated_copper_wire")).define('B', BOOKSHELVES)
                    .unlockedBy("has_library_core", recipes.has(CORE.get())).save(recipes.output()))
            .creativeTab().register();

    public static final TagKey<Item> MEMORY_1_TAG = MaterialTags.component("recipe_memory_1");
    public static final TagKey<Item> MEMORY_2_TAG = MaterialTags.component("recipe_memory_2");
    public static final TagKey<Item> MEMORY_3_TAG = MaterialTags.component("recipe_memory_3");
    public static final TagKey<Item> MEMORY_4_TAG = MaterialTags.component("recipe_memory_4");

    /** Recipe memory I: two basic memory and logic processors, redstone and a board. */
    public static final RegistryEntry<Item, RecipeMemoryItem> MEMORY_1 = memory(1, MEMORY_1_TAG,
            (recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("MLM").pattern("RBR")
                    .define('M', MaterialTags.component("basic_memory_processor"))
                    .define('L', MaterialTags.component("basic_logic_processor")).define('R', MaterialTags.REDSTONE)
                    .define('B', MaterialTags.component("circuit_board"))
                    .unlockedBy("has_library_core", recipes.has(CORE.get())).save(recipes.output()));
    /** Recipe memory II: four of tier I round an advanced memory processor and a board. */
    public static final RegistryEntry<Item, RecipeMemoryItem> MEMORY_2 = memory(2, MEMORY_2_TAG,
            (recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("MPM").pattern("MBM")
                    .define('M', MEMORY_1_TAG).define('P', MaterialTags.component("advanced_memory_processor"))
                    .define('B', MaterialTags.component("circuit_board"))
                    .unlockedBy("has_recipe_memory", recipes.has(MEMORY_1_TAG)).save(recipes.output()));
    /** Recipe memory III: four of tier II round an advanced logic processor and a tantalum capacitor. */
    public static final RegistryEntry<Item, RecipeMemoryItem> MEMORY_3 = memory(3, MEMORY_3_TAG,
            (recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("MPM").pattern("MCM")
                    .define('M', MEMORY_2_TAG).define('P', MaterialTags.component("advanced_logic_processor"))
                    .define('C', MaterialTags.component("tantalum_capacitor"))
                    .unlockedBy("has_recipe_memory", recipes.has(MEMORY_2_TAG)).save(recipes.output()));
    /** Recipe memory IV: four of tier III round an elite memory processor and superconductor wire. */
    public static final RegistryEntry<Item, RecipeMemoryItem> MEMORY_4 = memory(4, MEMORY_4_TAG,
            (recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("MPM").pattern("MSM")
                    .define('M', MEMORY_3_TAG).define('P', MaterialTags.component("elite_memory_processor"))
                    .define('S', MaterialTags.component("superconductor_wire"))
                    .unlockedBy("has_recipe_memory", recipes.has(MEMORY_3_TAG)).save(recipes.output()));

    /** The tiers in order, tier 1 first. */
    public static final List<RegistryEntry<Item, RecipeMemoryItem>> MEMORY = List.of(MEMORY_1, MEMORY_2, MEMORY_3,
            MEMORY_4);

    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<LibraryCoreBlockEntity>> CORE_BLOCK_ENTITY = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.BLOCK_ENTITY_TYPE).register("recipe_library_core",
                    () -> new BlockEntityType<>(LibraryCoreBlockEntity::new, Set.of(CORE.get()), null));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<LibraryShelfBlockEntity>> SHELF_BLOCK_ENTITY = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.BLOCK_ENTITY_TYPE).register("recipe_library_shelf",
                    () -> new BlockEntityType<>(LibraryShelfBlockEntity::new, Set.of(SHELF.get()), null));

    /** The shelf's memory slots. */
    public static final RegistryEntry<MenuType<?>, MenuType<LibraryShelfMenu>> SHELF_MENU = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.MENU)
            .register("recipe_library_shelf", () -> Platform.get().menus().menuType(LibraryShelfMenu::fromNetwork));

    private static final String INFO = "info." + MaxtechStorage.MOD_ID + ".recipe_library.";
    public static final String INFO_BOOK = INFO + "book";
    public static final String INFO_OVER = INFO + "over";
    public static final String INFO_STANDBY = INFO + "standby";
    public static final String INFO_CONFLICT = INFO + "conflict";
    public static final String INFO_SHELVES = INFO + "shelves";
    public static final String INFO_SHELF = INFO + "shelf";
    public static final String TAKE_REFUSED = INFO + "take_refused";
    public static final String SHELF_HELP = "gui." + MaxtechStorage.MOD_ID + ".recipe_library_shelf.help";

    static {
        ModContent.CONTENT.translation(INFO_BOOK, "Recipe Book: %s of %s recipes");
        ModContent.CONTENT.translation(INFO_OVER,
                "Recipe Book over capacity: %s of %s recipes. Add recipe memory or remove recipes");
        ModContent.CONTENT.translation(INFO_STANDBY, "This network already has a recipe library");
        ModContent.CONTENT.translation(INFO_CONFLICT, "Another library core touches these shelves: neither works");
        ModContent.CONTENT.translation(INFO_SHELVES, "%s shelves, %s recipe memory");
        ModContent.CONTENT.translation(INFO_SHELF, "Recipe memory: %s of %s slots, %s recipes");
        ModContent.CONTENT.translation(TAKE_REFUSED,
                "The Recipe Book holds %s recipes; without this memory it would hold only %s");
        ModContent.CONTENT.translation(SHELF_HELP, "Each memory adds recipes to its library's Recipe Book");
    }

    private LibraryContent() {
    }

    private static RegistryEntry<Item, RecipeMemoryItem> memory(int tier, TagKey<Item> tag,
            ContentRecipe<? super RecipeMemoryItem> recipe) {
        String name = "recipe_memory_" + tier;
        return ModContent.CONTENT.item(name, p -> new RecipeMemoryItem(tier, p))
                .model(ItemModel.flat(MaxtechStorage.id("item/" + name))).lang("Recipe Memory " + ROMAN[tier - 1])
                .tag(tag).recipe(recipe).creativeTab().register();
    }

    /** Loads the class during mod construction so the entries above are queued before registration runs. */
    public static void init() {
    }
}
