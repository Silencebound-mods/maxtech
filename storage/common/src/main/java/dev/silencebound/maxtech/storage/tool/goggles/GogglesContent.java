package dev.silencebound.maxtech.storage.tool.goggles;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

/** The network goggles (M6e area B) and their texts. */
public final class GogglesContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".";
    public static final String DESCRIPTION_KEY = "tooltip." + PREFIX + "network_goggles";
    public static final String ENERGY_KEY = "tooltip." + PREFIX + "network_goggles.energy";
    public static final String NO_POWER_KEY = "message." + PREFIX + "network_goggles.no_power";
    public static final String MODE_KEY = "info." + PREFIX + "network_goggles.mode";

    /** What the goggles' overlay shows; absent means {@link GogglesMode#ROUTES}. Synced for the tooltip. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<GogglesMode>> MODE = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.DATA_COMPONENT_TYPE)
            .register("goggles_mode", () -> DataComponentType.<GogglesMode>builder().persistent(GogglesMode.CODEC)
                    .networkSynchronized(NeoForgeStreamCodecs.enumCodec(GogglesMode.class)).build());

    // Two display-glass lenses on a signal alloy frame, with a logic processor to read the network.
    public static final RegistryEntry<Item, NetworkGogglesItem> NETWORK_GOGGLES = ModContent.CONTENT
            .item("network_goggles", NetworkGogglesItem::new)
            .model(ItemModel.flat(MaxtechStorage.id("item/network_goggles"))).lang("Network Goggles")
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.TOOLS, item).pattern("PLP").pattern("D D")
                    .define('P', MaterialTags.SIGNAL_ALLOY_PLATE)
                    .define('L', MaterialTags.component("basic_logic_processor"))
                    .define('D', MaterialTags.component("display_glass"))
                    .unlockedBy("has_display_glass", recipes.has(MaterialTags.component("display_glass")))
                    .save(recipes.output()))
            .creativeTab().register();

    static {
        ModContent.CONTENT.translation(DESCRIPTION_KEY,
                "Wear or hold to see the storage network you look at: zone, channel use and route in the action bar,"
                        + " and the network around you through walls. Sneak-use to switch between routes and devices."
                        + " Charge in any FE charger.");
        ModContent.CONTENT.translation(MODE_KEY, "View: %s");
        ModContent.CONTENT.translation(GogglesMode.ROUTES.key(), "routes and channel use");
        ModContent.CONTENT.translation(GogglesMode.DEVICES.key(), "devices by role");
        ModContent.CONTENT.translation(ENERGY_KEY, "Energy: %s / %s MU");
        ModContent.CONTENT.translation(NO_POWER_KEY, "The network goggles are out of power; charge them");
        ModContent.CONTENT.translation(GogglesView.READOUT_KEY,
                "Network #%s, zone %s: segment %s%% of %s channels, %s segments to the root");
        ModContent.CONTENT.translation(GogglesView.READOUT_ROOT_KEY, "Network #%s, zone %s: route root");
        ModContent.CONTENT.translation(GogglesView.BORDER_KEY, ", painted zone border");
    }

    private GogglesContent() {
    }

    /** Loads the class during mod construction so the entries above are queued before registration runs. */
    public static void init() {
    }
}
