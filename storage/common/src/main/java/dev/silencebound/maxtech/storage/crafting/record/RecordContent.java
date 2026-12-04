package dev.silencebound.maxtech.storage.crafting.record;

import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.world.item.Item;

/** Record once (batch D): the recipe recorder and the texts of recordings. */
public final class RecordContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".record";

    /** Starts a recording on the interface it is used on, as the interface's Record button does. */
    public static final RegistryEntry<Item, RecipeRecorderItem> RECORDER = ModContent.CONTENT
            .item("recipe_recorder", RecipeRecorderItem::new)
            .model(ItemModel.flat(MaxtechStorage.id("item/recipe_recorder"))).lang("Recipe Recorder")
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.TOOLS, item).pattern(" R ").pattern("PGP")
                    .pattern(" I ").define('R', MaterialTags.REDSTONE).define('P', MaterialTags.SIGNAL_ALLOY_PLATE)
                    .define('G', MaterialTags.GLASS_BLOCKS).define('I', MaterialTags.IRON_INGOT)
                    .unlockedBy("has_signal_alloy_plate", recipes.has(MaterialTags.SIGNAL_ALLOY_PLATE))
                    .save(recipes.output()))
            .creativeTab().register();

    public static final String DESCRIPTION_KEY = "tooltip." + PREFIX + ".recorder";
    public static final String STARTED_KEY = "message." + PREFIX + ".started";
    public static final String DONE_KEY = "message." + PREFIX + ".done";
    public static final String TIMED_OUT_KEY = "message." + PREFIX + ".timed_out";
    public static final String NOTHING_KEY = "message." + PREFIX + ".nothing";
    public static final String OUTPUTS_CUT_KEY = "message." + PREFIX + ".outputs_cut";
    public static final String CANCELLED_KEY = "message." + PREFIX + ".cancelled";
    public static final String NO_MACHINE_KEY = "message." + PREFIX + ".no_machine";
    public static final String NO_NETWORK_KEY = "message." + PREFIX + ".no_network";
    public static final String DENIED_KEY = "message." + PREFIX + ".denied";
    public static final String CAPTION_KEY = "gui." + PREFIX + ".caption";
    public static final String START_KEY = "gui." + PREFIX + ".start";
    public static final String STOP_KEY = "gui." + PREFIX + ".stop";
    public static final String HINT_KEY = "gui." + PREFIX + ".hint";

    static {
        ModContent.CONTENT.translation(DESCRIPTION_KEY,
                "Use on an interface to record once: craft one recipe by hand in the machine it faces. Use it again to stop");
        ModContent.CONTENT.translation(STARTED_KEY, "Recording: craft once by hand in the machine");
        ModContent.CONTENT.translation(DONE_KEY,
                "Recorded: review and save it in the Recipe Book of an Encoding Terminal");
        ModContent.CONTENT.translation(TIMED_OUT_KEY, "Recording timed out");
        ModContent.CONTENT.translation(OUTPUTS_CUT_KEY, "(only the first 6 outputs: a recipe holds 6)");
        ModContent.CONTENT.translation(NOTHING_KEY, "Nothing recorded: it needs an input and an output");
        ModContent.CONTENT.translation(CANCELLED_KEY, "Recording cancelled: the interface is gone");
        ModContent.CONTENT.translation(NO_MACHINE_KEY, "The interface faces no machine");
        ModContent.CONTENT.translation(NO_NETWORK_KEY, "The interface is on no network");
        ModContent.CONTENT.translation(DENIED_KEY, "You may not use this interface");
        ModContent.CONTENT.translation(CAPTION_KEY, "Record once");
        ModContent.CONTENT.translation(START_KEY, "Record");
        ModContent.CONTENT.translation(STOP_KEY, "Stop");
        ModContent.CONTENT.translation(HINT_KEY,
                "Craft once by hand in the machine: what goes in and comes out opens in the Recipe Book for review");
    }

    private RecordContent() {
    }

    /** Loads the class during mod construction, which registers everything above. */
    public static void init() {
        Recordings.init();
    }
}
