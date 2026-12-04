package dev.silencebound.maxtech.storage.crafting.share;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;

/** Sharing recipes (batch D, commit 2): the Recipe data item, the library core's screen and their texts. */
public final class ShareContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".recipe_share";

    /** Carries recipes from one library to another; plain crafting recipe, no research (batch D decision 12). */
    public static final RegistryEntry<Item, RecipeDataItem> RECIPE_DATA = ModContent.CONTENT
            .item("recipe_data", RecipeDataItem::new).model(ItemModel.flat(MaxtechStorage.id("item/recipe_data")))
            .lang("Recipe Data")
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("PRP").pattern("PDP")
                    .define('P', MaterialTags.SIGNAL_ALLOY_PLATE).define('R', MaterialTags.REDSTONE)
                    .define('D', MaterialTags.DATA_CRYSTAL)
                    .unlockedBy("has_data_crystal", recipes.has(MaterialTags.DATA_CRYSTAL)).save(recipes.output()))
            .creativeTab().register();

    /** The library core's screen. */
    public static final RegistryEntry<MenuType<?>, MenuType<LibraryCoreMenu>> MENU = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.MENU)
            .register("recipe_library_core", () -> Platform.get().menus().menuType(LibraryCoreMenu::fromNetwork));

    public static final String EMPTY_KEY = "tooltip." + PREFIX + ".empty";
    public static final String HOLDS_KEY = "tooltip." + PREFIX + ".holds";
    public static final String RECIPES_KEY = "gui." + PREFIX + ".recipes";
    public static final String MEMORY_KEY = "gui." + PREFIX + ".memory";
    public static final String SHELVES_KEY = "gui." + PREFIX + ".shelves";
    public static final String SHARE_KEY = "gui." + PREFIX + ".share";
    public static final String SLOT_HINT_KEY = "gui." + PREFIX + ".slot_hint";
    public static final String COPY_KEY = "gui." + PREFIX + ".copy";
    public static final String COPY_HINT_KEY = "gui." + PREFIX + ".copy_hint";
    public static final String IMPORT_KEY = "gui." + PREFIX + ".import";
    public static final String IMPORT_HINT_KEY = "gui." + PREFIX + ".import_hint";
    public static final String IMPORT_HELD_KEY = "gui." + PREFIX + ".import_held";
    public static final String MORE_KEY = "gui." + PREFIX + ".more";
    public static final String VIEW_ONLY_KEY = "gui." + PREFIX + ".view_only";
    public static final String STANDBY_KEY = "gui." + PREFIX + ".standby";
    public static final String CONFLICT_KEY = "gui." + PREFIX + ".conflict";
    public static final String NOT_FORMED_KEY = "gui." + PREFIX + ".not_formed";
    public static final String COPIED_KEY = "gui." + PREFIX + ".copied";
    public static final String IMPORTED_KEY = "gui." + PREFIX + ".imported";
    public static final String FULL_KEY = "gui." + PREFIX + ".full";
    public static final String NO_ITEM_KEY = "gui." + PREFIX + ".no_item";
    public static final String NOTHING_SELECTED_KEY = "gui." + PREFIX + ".nothing_selected";
    public static final String TOO_MANY_KEY = "gui." + PREFIX + ".too_many";
    public static final String EMPTY_ITEM_KEY = "gui." + PREFIX + ".empty_item";
    public static final String DENIED_KEY = "gui." + PREFIX + ".denied";
    public static final String NO_LIBRARY_KEY = "gui." + PREFIX + ".no_library";
    public static final String NO_DATA_KEY = "gui." + PREFIX + ".no_data";

    static {
        ModContent.CONTENT.translation(EMPTY_KEY, "Empty: copy recipes onto it at a Recipe Library core");
        ModContent.CONTENT.translation(HOLDS_KEY, "Holds %s recipes");
        ModContent.CONTENT.translation(RECIPES_KEY, "Recipes  %s / %s");
        ModContent.CONTENT.translation(MEMORY_KEY, "Memory  I x%s   II x%s   III x%s   IV x%s");
        ModContent.CONTENT.translation(SHELVES_KEY, "%s shelves");
        ModContent.CONTENT.translation(SHARE_KEY, "Share");
        ModContent.CONTENT.translation(SLOT_HINT_KEY, "Recipe data: holds copied recipes");
        ModContent.CONTENT.translation(COPY_KEY, "Copy selected");
        ModContent.CONTENT.translation(COPY_HINT_KEY,
                "Copies the %s recipes selected in the Recipe Book onto the item, replacing what it holds");
        ModContent.CONTENT.translation(IMPORT_KEY, "Import (%s)");
        ModContent.CONTENT.translation(IMPORT_HINT_KEY, "Import %s recipes");
        ModContent.CONTENT.translation(IMPORT_HELD_KEY, "%s already in the book are skipped");
        ModContent.CONTENT.translation(MORE_KEY, "More memory = more recipes");
        ModContent.CONTENT.translation(VIEW_ONLY_KEY, "View only: copying and importing need craft access");
        ModContent.CONTENT.translation(STANDBY_KEY, "This network already has a recipe library");
        ModContent.CONTENT.translation(CONFLICT_KEY, "Another library core touches these shelves: neither works");
        ModContent.CONTENT.translation(NOT_FORMED_KEY, "No shelves: the library is not formed");
        ModContent.CONTENT.translation(COPIED_KEY, "Copied %s recipes onto the item");
        ModContent.CONTENT.translation(IMPORTED_KEY, "Imported %s recipes, skipped %s");
        ModContent.CONTENT.translation(FULL_KEY, "Book full: imported %s, skipped %s, %s not imported");
        ModContent.CONTENT.translation(NO_ITEM_KEY, "Put recipe data in the slot");
        ModContent.CONTENT.translation(NOTHING_SELECTED_KEY,
                "Select recipes in the Recipe Book of an Encoding Terminal first");
        ModContent.CONTENT.translation(TOO_MANY_KEY, "%s selected: recipe data holds at most 2,048");
        ModContent.CONTENT.translation(EMPTY_ITEM_KEY, "The item holds no recipes");
        ModContent.CONTENT.translation(DENIED_KEY, "Copying and importing need craft access");
        ModContent.CONTENT.translation(NO_LIBRARY_KEY, "The library does not work");
        ModContent.CONTENT.translation(NO_DATA_KEY,
                "No data: this world no longer holds this item's recipes, or it comes from another world");
    }

    private ShareContent() {
    }

    /** Loads the class during mod construction, which registers everything above. */
    public static void init() {
    }
}
