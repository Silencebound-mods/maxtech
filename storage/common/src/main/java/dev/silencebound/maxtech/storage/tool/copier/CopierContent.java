package dev.silencebound.maxtech.storage.tool.copier;

import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.ItemModel;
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
    public static final String PICK_ON_KEY = "message." + PREFIX + ".pick_on";
    public static final String PICK_OFF_KEY = "message." + PREFIX + ".pick_off";
    public static final String PICK_DISPLAY_KEY = "message." + PREFIX + ".pick_display";
    public static final String PICK_FIRST_KEY = "message." + PREFIX + ".pick_first";
    public static final String PICK_DONE_KEY = "message." + PREFIX + ".pick_done";
    public static final String PICK_NOTHING_KEY = "message." + PREFIX + ".pick_nothing";
    public static final String PICK_FAR_KEY = "message." + PREFIX + ".pick_far";
    public static final String DENIED_KEY = "message." + PREFIX + ".denied";

    static {
        ModContent.CONTENT.translation(DESCRIPTION_KEY,
                "Sneak-use on a display: copy its settings. Use on a display: paste them on its whole wall. Sneak-use in the air: pick mode, click a display, then what it should show");
        ModContent.CONTENT.translation(COPIED_KEY, "Display settings copied");
        ModContent.CONTENT.translation(PASTED_KEY, "Pasted on %s display(s)");
        ModContent.CONTENT.translation(PARTLY_KEY, "Pasted on %s display(s); no access to %s");
        ModContent.CONTENT.translation(EMPTY_KEY, "Nothing copied yet: sneak-use a display first");
        ModContent.CONTENT.translation(PICK_ON_KEY, "Pick mode: click a display, then what it should show");
        ModContent.CONTENT.translation(PICK_OFF_KEY, "Pick mode ended");
        ModContent.CONTENT.translation(PICK_DISPLAY_KEY, "Display chosen: now click what it should show");
        ModContent.CONTENT.translation(PICK_FIRST_KEY, "Click a display first");
        ModContent.CONTENT.translation(PICK_DONE_KEY, "The display now shows: %s");
        ModContent.CONTENT.translation(PICK_NOTHING_KEY, "There is nothing to show there");
        ModContent.CONTENT.translation(PICK_FAR_KEY, "That is too far from the display");
        ModContent.CONTENT.translation(DENIED_KEY, "You may not copy this display");
    }

    private CopierContent() {
    }

    /** Loads the class, which registers everything above. */
    public static void init() {
    }
}
