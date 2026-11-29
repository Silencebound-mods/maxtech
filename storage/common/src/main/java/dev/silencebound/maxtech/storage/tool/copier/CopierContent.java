package dev.silencebound.maxtech.storage.tool.copier;

import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.lib.platform.RegistryEntry;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.world.item.Item;

/** The display copier and its texts. */
public final class CopierContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".display_copier";

    public static final RegistryEntry<Item, DisplayCopierItem> COPIER = ModContent.CONTENT
            .item("display_copier", DisplayCopierItem::new)
            .model(ItemModel.flat(MaxtechStorage.id("item/display_copier"))).lang("Display Copier")
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.TOOLS, item).pattern(" L ").pattern("PIP")
                    .define('P', MaterialTags.SIGNAL_ALLOY_PLATE)
                    .define('L', MaterialTags.component("basic_logic_processor")).define('I', MaterialTags.IRON_INGOT)
                    .unlockedBy("has_signal_alloy_plate", recipes.has(MaterialTags.SIGNAL_ALLOY_PLATE))
                    .save(recipes.output()))
            .creativeTab().register();

    public static final String DESCRIPTION_KEY = "tooltip." + PREFIX;
    public static final String COPIED_KEY = "message." + PREFIX + ".copied";
    public static final String PASTED_KEY = "message." + PREFIX + ".pasted";
    public static final String PARTLY_KEY = "message." + PREFIX + ".partly";
    public static final String EMPTY_KEY = "message." + PREFIX + ".empty";
    public static final String DENIED_KEY = "message." + PREFIX + ".denied";

    static {
        ModContent.CONTENT.translation(DESCRIPTION_KEY,
                "Sneak-use on a display: copy its settings. Use on a display: paste them on its whole wall");
        ModContent.CONTENT.translation(COPIED_KEY, "Display settings copied");
        ModContent.CONTENT.translation(PASTED_KEY, "Pasted on %s display(s)");
        ModContent.CONTENT.translation(PARTLY_KEY, "Pasted on %s display(s); no access to %s");
        ModContent.CONTENT.translation(EMPTY_KEY, "Nothing copied yet: sneak-use a display first");
        ModContent.CONTENT.translation(DENIED_KEY, "You may not copy this display");
    }

    private CopierContent() {
    }

    /** Loads the class, which registers everything above. */
    public static void init() {
    }
}
