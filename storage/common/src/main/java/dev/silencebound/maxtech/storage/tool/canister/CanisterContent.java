package dev.silencebound.maxtech.storage.tool.canister;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageModules;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/** The network canister in its three tiers, the slot upgrade, the contents component and their texts. */
public final class CanisterContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".";
    public static final String NO_NETWORK_KEY = "message." + PREFIX + "canister.no_network";
    public static final String NO_RESOURCE_KEY = "message." + PREFIX + "canister.no_resource";
    public static final String CLEARED_KEY = "message." + PREFIX + "canister.cleared";
    public static final String SELECTED_KEY = "message." + PREFIX + "canister.selected";
    public static final String UPGRADED_KEY = "message." + PREFIX + "canister.upgraded";
    public static final String UPGRADE_FULL_KEY = "message." + PREFIX + "canister.upgrade_full";
    public static final String CAPACITY_KEY = "tooltip." + PREFIX + "canister.capacity";
    public static final String SLOT_KEY = "tooltip." + PREFIX + "canister.slot";
    public static final String SLOT_ACTIVE_KEY = "tooltip." + PREFIX + "canister.slot_active";
    public static final String FREE_KEY = "tooltip." + PREFIX + "canister.free";
    public static final String AMOUNT_KEY = "tooltip." + PREFIX + "canister.amount";
    public static final String AMOUNT_ONLY_KEY = "tooltip." + PREFIX + "canister.amount_only";
    public static final String SCROLL_HINT_KEY = "tooltip." + PREFIX + "canister.scroll_hint";
    public static final String UPGRADE_HINT_KEY = "tooltip." + PREFIX + "canister.upgrade_hint";

    private static final TagKey<Item> EMPTY_BUCKETS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "buckets/empty"));

    /** A canister's slots and their contents. Synced for the tooltip and the bar. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<CanisterContents>> CONTENTS = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.DATA_COMPONENT_TYPE)
            .register("canister_contents", () -> DataComponentType.<CanisterContents>builder()
                    .persistent(CanisterContents.CODEC).networkSynchronized(CanisterContents.STREAM_CODEC).build());

    // Each tier: a bucket behind glass in its tier's metal, an oscillator for the link and an I/O processor of the
    // tier.
    public static final RegistryEntry<Item, NetworkCanisterItem> NETWORK_CANISTER = canister("network_canister",
            "Network Canister", 1, MaterialTags.IRON_INGOT, "basic_io_processor");
    public static final RegistryEntry<Item, NetworkCanisterItem> ADVANCED_NETWORK_CANISTER = canister(
            "advanced_network_canister", "Advanced Network Canister", 2, MaterialTags.TANTALUM_INGOT,
            "advanced_io_processor");
    public static final RegistryEntry<Item, NetworkCanisterItem> ELITE_NETWORK_CANISTER = canister(
            "elite_network_canister", "Elite Network Canister", 3, MaterialTags.DATA_CRYSTAL, "elite_io_processor");

    // Signal alloy round a bucket, glass to see the slots and a logic processor to switch between them.
    public static final RegistryEntry<Item, CanisterSlotUpgradeItem> SLOT_UPGRADE = ModContent.CONTENT
            .item("canister_slot_upgrade", CanisterSlotUpgradeItem::new)
            .model(ItemModel.flat(MaxtechStorage.id("item/canister_slot_upgrade"))).lang("Canister Slot Upgrade")
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.TOOLS, item).pattern("PGP").pattern("GBG")
                    .pattern("PLP").define('P', MaterialTags.SIGNAL_ALLOY_PLATE).define('G', MaterialTags.GLASS_BLOCKS)
                    .define('B', EMPTY_BUCKETS).define('L', MaterialTags.component("basic_logic_processor"))
                    .unlockedBy("has_logic_processor", recipes.has(MaterialTags.component("basic_logic_processor")))
                    .save(StorageModules.gate(recipes.output(), StorageModules.WIRELESS)))
            .creativeTab().register();

    static {
        ModContent.CONTENT.translation(NO_NETWORK_KEY, "The canister reaches no network");
        ModContent.CONTENT.translation(NO_RESOURCE_KEY,
                "This slot holds nothing yet: fill it from a tank or the world first");
        ModContent.CONTENT.translation(CLEARED_KEY, "Slot %s is free for another resource");
        ModContent.CONTENT.translation(SELECTED_KEY, "Slot %s: %s");
        ModContent.CONTENT.translation(UPGRADED_KEY, "The canister has %s slots now");
        ModContent.CONTENT.translation(UPGRADE_FULL_KEY, "The canister has the most slots already");
        ModContent.CONTENT.translation(CAPACITY_KEY, "%s buckets per slot");
        ModContent.CONTENT.translation(SLOT_KEY, "  %s: %s");
        ModContent.CONTENT.translation(SLOT_ACTIVE_KEY, "> %s: %s");
        ModContent.CONTENT.translation(FREE_KEY, "Free");
        ModContent.CONTENT.translation(AMOUNT_KEY, "%s %s / %s");
        ModContent.CONTENT.translation(AMOUNT_ONLY_KEY, "%s %s");
        ModContent.CONTENT.translation(SCROLL_HINT_KEY, "Sneak and scroll to pick a slot");
        ModContent.CONTENT.translation(UPGRADE_HINT_KEY, "Use with a network canister in the other hand");
    }

    private CanisterContent() {
    }

    private static RegistryEntry<Item, NetworkCanisterItem> canister(String name, String lang, int tier,
            TagKey<Item> metal, String processor) {
        return ModContent.CONTENT.item(name, properties -> new NetworkCanisterItem(properties, tier))
                .model(ItemModel.flat(MaxtechStorage.id("item/" + name))).lang(lang)
                .recipe((recipes, item) -> recipes.shaped(RecipeCategory.TOOLS, item).pattern("MOM").pattern("GBG")
                        .pattern("MPM").define('M', metal).define('O', MaterialTags.component("oscillator"))
                        .define('G', MaterialTags.GLASS_BLOCKS).define('B', EMPTY_BUCKETS)
                        .define('P', MaterialTags.component(processor))
                        .unlockedBy("has_oscillator", recipes.has(MaterialTags.component("oscillator")))
                        .save(StorageModules.gate(recipes.output(), StorageModules.WIRELESS)))
                .creativeTab().register();
    }

    /** Loads the class during mod construction so the entries above are queued, and registers the slot payload. */
    public static void init() {
        CanisterSelect.register();
    }
}
