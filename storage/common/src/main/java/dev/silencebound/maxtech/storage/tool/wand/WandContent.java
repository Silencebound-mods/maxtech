package dev.silencebound.maxtech.storage.tool.wand;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageModules;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/** The network builder's wand, its components and its texts. */
public final class WandContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".";
    private static final Registrar<DataComponentType<?>> COMPONENTS = Registrars.create(MaxtechStorage.MOD_ID,
            Registries.DATA_COMPONENT_TYPE);
    public static final String DESCRIPTION_KEY = "tooltip." + PREFIX + "builders_wand";
    public static final String MODE_KEY = "tooltip." + PREFIX + "builders_wand.mode";
    public static final String BLOCK_KEY = "tooltip." + PREFIX + "builders_wand.block";
    public static final String NO_BLOCK_TOOLTIP_KEY = "tooltip." + PREFIX + "builders_wand.no_block";
    public static final String CORNER_KEY = "tooltip." + PREFIX + "builders_wand.corner";
    public static final String MODE_SET_KEY = "message." + PREFIX + "builders_wand.mode_set";
    public static final String BLOCK_SET_KEY = "message." + PREFIX + "builders_wand.block_set";
    public static final String BLOCK_REFUSED_KEY = "message." + PREFIX + "builders_wand.block_refused";
    public static final String CORNER_SET_KEY = "message." + PREFIX + "builders_wand.corner_set";
    public static final String CORNER_CLEARED_KEY = "message." + PREFIX + "builders_wand.corner_cleared";
    public static final String OTHER_LEVEL_KEY = "message." + PREFIX + "builders_wand.other_level";
    public static final String PLACED_KEY = "message." + PREFIX + "builders_wand.placed";
    public static final String REPLACED_KEY = "message." + PREFIX + "builders_wand.replaced";
    public static final String SHORT_KEY = "message." + PREFIX + "builders_wand.short";
    public static final String FULL_KEY = "message." + PREFIX + "builders_wand.full";
    public static final String SKIPPED_KEY = "message." + PREFIX + "builders_wand.skipped";
    public static final String TOO_LARGE_KEY = "message." + PREFIX + "builders_wand.too_large";
    public static final String NO_NETWORK_KEY = "message." + PREFIX + "builders_wand.no_network";
    public static final String NO_BLOCK_KEY = "message." + PREFIX + "builders_wand.no_block";
    public static final String UNDONE_KEY = "message." + PREFIX + "builders_wand.undone";
    public static final String NOTHING_TO_UNDO_KEY = "message." + PREFIX + "builders_wand.nothing_to_undo";

    /** What a use does. Synced for the tooltip and the preview. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<WandMode>> MODE = COMPONENTS
            .register("wand_mode", () -> DataComponentType.<WandMode>builder().persistent(WandMode.CODEC)
                    .networkSynchronized(WandMode.STREAM_CODEC).build());
    /** The first corner of the next two-corner action. Synced for the tooltip and the preview. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<GlobalPos>> CORNER = COMPONENTS
            .register("wand_corner", () -> DataComponentType.<GlobalPos>builder().persistent(GlobalPos.CODEC)
                    .networkSynchronized(GlobalPos.STREAM_CODEC).build());
    /** The block shapes are built with and replace puts in. Synced for the tooltip and the preview. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Block>> BLOCK = COMPONENTS.register(
            "wand_block", () -> DataComponentType.<Block>builder().persistent(BuiltInRegistries.BLOCK.byNameCodec())
                    .networkSynchronized(ByteBufCodecs.registry(Registries.BLOCK)).build());

    // Lumen quartz to shape the blocks, an oscillator for the link and an I/O processor to pull from the network.
    public static final RegistryEntry<Item, BuildersWandItem> BUILDERS_WAND = ModContent.CONTENT
            .item("builders_wand", BuildersWandItem::new).model(ItemModel.flat(MaxtechStorage.id("item/builders_wand")))
            .lang("Network Builder's Wand")
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.TOOLS, item).pattern(" QO").pattern(" IQ")
                    .pattern("P  ").define('Q', MaterialTags.LUMEN_QUARTZ)
                    .define('O', MaterialTags.component("oscillator"))
                    .define('I', MaterialTags.component("advanced_io_processor"))
                    .define('P', MaterialTags.SIGNAL_ALLOY_INGOT)
                    .unlockedBy("has_oscillator", recipes.has(MaterialTags.component("oscillator")))
                    .save(StorageModules.gate(recipes.output(), StorageModules.WIRELESS)))
            .creativeTab().register();

    static {
        ModContent.CONTENT.translation(DESCRIPTION_KEY,
                "Builds with blocks from the bound network. Use on two blocks for the corners; extend adds a layer to"
                        + " the clicked surface. Sneak-use on a controller to bind, on a block to pick it; sneak-use in"
                        + " the air changes the mode, use in the air undoes the last action.");
        ModContent.CONTENT.translation(MODE_KEY, "Mode: %s");
        ModContent.CONTENT.translation(BLOCK_KEY, "Block: %s");
        ModContent.CONTENT.translation(NO_BLOCK_TOOLTIP_KEY, "Block: none picked");
        ModContent.CONTENT.translation(CORNER_KEY, "First corner: %s, %s, %s");
        ModContent.CONTENT.translation(MODE_SET_KEY, "Mode: %s");
        ModContent.CONTENT.translation(BLOCK_SET_KEY, "Building with %s");
        ModContent.CONTENT.translation(BLOCK_REFUSED_KEY, "The wand can't build with %s");
        ModContent.CONTENT.translation(CORNER_SET_KEY, "First corner at %s, %s, %s; use on the second");
        ModContent.CONTENT.translation(CORNER_CLEARED_KEY, "First corner dropped");
        ModContent.CONTENT.translation(OTHER_LEVEL_KEY, "The last action was in another dimension");
        ModContent.CONTENT.translation(PLACED_KEY, "Placed %s blocks");
        ModContent.CONTENT.translation(REPLACED_KEY, "Replaced %s blocks");
        ModContent.CONTENT.translation(SHORT_KEY, "%s; the network ran out of blocks");
        ModContent.CONTENT.translation(FULL_KEY, "%s; the network has no room for more");
        ModContent.CONTENT.translation(SKIPPED_KEY, "%s; %s spots were blocked or protected");
        ModContent.CONTENT.translation(TOO_LARGE_KEY, "That is %s blocks; the wand changes at most %s at once");
        ModContent.CONTENT.translation(NO_NETWORK_KEY,
                "No network in reach: bind the wand to a controller and stay in its wireless range");
        ModContent.CONTENT.translation(NO_BLOCK_KEY, "Pick a block first: sneak-use the wand on it");
        ModContent.CONTENT.translation(UNDONE_KEY, "Undone: %s blocks back to the network, %s restored, %s left");
        ModContent.CONTENT.translation(NOTHING_TO_UNDO_KEY, "Nothing to undo");
        for (WandMode mode : WandMode.values()) {
            ModContent.CONTENT.translation(modeKey(mode), title(mode.getSerializedName()));
        }
    }

    private WandContent() {
    }

    /** The lang key of {@code mode}'s name. */
    public static String modeKey(WandMode mode) {
        return "tooltip." + PREFIX + "builders_wand.mode." + mode.getSerializedName();
    }

    private static String title(String name) {
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** Loads the class during mod construction so the entries above are queued, and clears undo on server stop. */
    public static void init() {
        WandActions.init();
    }
}
