package dev.silencebound.maxtech.storage.tool.uplink;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageModules;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The pocket uplink (M6e), its settings component, its menu type and its texts. */
public final class UplinkContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".";
    public static final String ON_KEY = "message." + PREFIX + "uplink.on";
    public static final String OFF_KEY = "message." + PREFIX + "uplink.off";
    public static final String FILTER_ANY_KEY = "tooltip." + PREFIX + "uplink.filter_any";
    public static final String FILTER_KEY = "tooltip." + PREFIX + "uplink.filter";
    public static final String DENY_KEY = "tooltip." + PREFIX + "uplink.deny";
    public static final String MAGNET_ON_KEY = "message." + PREFIX + "uplink.magnet_on";
    public static final String MAGNET_OFF_KEY = "message." + PREFIX + "uplink.magnet_off";
    public static final String MAGNET_NONE_KEY = "message." + PREFIX + "uplink.magnet_none";
    public static final String MAGNET_TOOLTIP_ON_KEY = "tooltip." + PREFIX + "uplink.magnet_on";
    public static final String MAGNET_TOOLTIP_OFF_KEY = "tooltip." + PREFIX + "uplink.magnet_off";
    /** The magnet key's name. */
    public static final String MAGNET_KEY_NAME = "key." + PREFIX + "toggle_uplink_magnet";
    public static final String GUI_MAGNET_ON_KEY = "gui." + PREFIX + "uplink.magnet_on";
    public static final String GUI_MAGNET_OFF_KEY = "gui." + PREFIX + "uplink.magnet_off";
    public static final String GUI_OVERFLOW_ON_KEY = "gui." + PREFIX + "uplink.overflow_on";
    public static final String GUI_OVERFLOW_OFF_KEY = "gui." + PREFIX + "uplink.overflow_off";
    public static final String GUI_ALLOW_KEY = "gui." + PREFIX + "uplink.allow";
    public static final String GUI_DENY_KEY = "gui." + PREFIX + "uplink.deny";
    public static final String GUI_HINT_KEY = "gui." + PREFIX + "uplink.hint";
    public static final String GUI_HINT_ALLOW_KEY = "gui." + PREFIX + "uplink.hint_allow";
    public static final String GUI_HINT_DENY_KEY = "gui." + PREFIX + "uplink.hint_deny";

    /** A pocket uplink's overflow switch and filter. Synced for its tooltip. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<UplinkSettings>> SETTINGS = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.DATA_COMPONENT_TYPE)
            .register("uplink_settings", () -> DataComponentType.<UplinkSettings>builder()
                    .persistent(UplinkSettings.CODEC).networkSynchronized(UplinkSettings.STREAM_CODEC).build());

    /** The uplink's settings GUI. */
    public static final RegistryEntry<MenuType<?>, MenuType<UplinkMenu>> MENU = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.MENU)
            .register("pocket_uplink", () -> Platform.get().menus().menuType(UplinkMenu::fromNetwork));

    // A hopper to catch what the inventory cannot hold, an oscillator for the carrier, an I/O processor for the link.
    public static final RegistryEntry<Item, PocketUplinkItem> POCKET_UPLINK = ModContent.CONTENT
            .item("pocket_uplink", PocketUplinkItem::new).model(ItemModel.flat(MaxtechStorage.id("item/pocket_uplink")))
            .lang("Pocket Uplink")
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.TOOLS, item).pattern("PHP").pattern("OIO")
                    .pattern("PPP").define('P', MaterialTags.SIGNAL_ALLOY_PLATE).define('H', Items.HOPPER)
                    .define('O', MaterialTags.component("oscillator"))
                    .define('I', MaterialTags.component("advanced_io_processor"))
                    .unlockedBy("has_oscillator", recipes.has(MaterialTags.component("oscillator")))
                    .save(StorageModules.gate(recipes.output(), StorageModules.WIRELESS)))
            .creativeTab().register();

    static {
        ModContent.CONTENT.translation(ON_KEY, "Pickup overflow on");
        ModContent.CONTENT.translation(OFF_KEY, "Pickup overflow off");
        ModContent.CONTENT.translation(FILTER_ANY_KEY, "Overflows every item");
        ModContent.CONTENT.translation(FILTER_KEY, "Overflows only:");
        ModContent.CONTENT.translation(DENY_KEY, "Overflows all but:");
        ModContent.CONTENT.translation(MAGNET_ON_KEY, "Pickup magnet on");
        ModContent.CONTENT.translation(MAGNET_OFF_KEY, "Pickup magnet off");
        ModContent.CONTENT.translation(MAGNET_NONE_KEY, "You carry no pocket uplink");
        ModContent.CONTENT.translation(MAGNET_TOOLTIP_ON_KEY, "Pickup magnet on");
        ModContent.CONTENT.translation(MAGNET_TOOLTIP_OFF_KEY, "Pickup magnet off");
        ModContent.CONTENT.translation(MAGNET_KEY_NAME, "Toggle the pickup magnet");
        ModContent.CONTENT.translation(GUI_MAGNET_ON_KEY, "Magnet: on");
        ModContent.CONTENT.translation(GUI_MAGNET_OFF_KEY, "Magnet: off");
        ModContent.CONTENT.translation(GUI_OVERFLOW_ON_KEY, "Overflow: on");
        ModContent.CONTENT.translation(GUI_OVERFLOW_OFF_KEY, "Overflow: off");
        ModContent.CONTENT.translation(GUI_ALLOW_KEY, "Allow list");
        ModContent.CONTENT.translation(GUI_DENY_KEY, "Deny list");
        ModContent.CONTENT.translation(GUI_HINT_KEY, "Click a slot with an item to list it, empty-handed to clear it");
        ModContent.CONTENT.translation(GUI_HINT_ALLOW_KEY, "Only listed items; an empty list takes everything");
        ModContent.CONTENT.translation(GUI_HINT_DENY_KEY, "Everything but listed items");
    }

    private UplinkContent() {
    }

    /**
     * Loads the class during mod construction so the entries above are queued before registration runs, and registers
     * the magnet key's payload.
     */
    public static void init() {
        UplinkMagnet.register();
        UplinkMenu.register();
    }
}
