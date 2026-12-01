package dev.silencebound.maxtech.storage.tool.universal;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageModules;
import dev.silencebound.maxtech.storage.registry.ModContent;
import dev.silencebound.maxtech.storage.signal.SignalContent;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletContent;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * The universal wireless terminal (owner 2026-12-01): item, recipe serializer, texts and the screen-switch payload. It
 * depends on the wireless module like its three components: {@code StorageModules} hides it and its recipe is gated
 * with that switch.
 */
public final class UniversalContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".";
    /** The JEI information page's text. */
    public static final String INFO_KEY = "jei." + PREFIX + "universal_terminal.info";

    /** The recipe that keeps the components' data; see {@link UniversalTerminalRecipe}. */
    public static final RegistryEntry<RecipeSerializer<?>, RecipeSerializer<UniversalTerminalRecipe>> RECIPE = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.RECIPE_SERIALIZER)
            .register("universal_terminal", () -> UniversalTerminalRecipe.SERIALIZER);

    // The three pocket devices in one case: their links, charge and settings are kept by the recipe.
    public static final RegistryEntry<Item, UniversalTerminalItem> UNIVERSAL_TERMINAL = ModContent.CONTENT
            .item("universal_terminal", UniversalTerminalItem::new)
            .model(ItemModel.flat(MaxtechStorage.id("item/universal_terminal"))).lang("Universal Wireless Terminal")
            .recipe((recipes, item) -> StorageModules.gate(recipes.output(), StorageModules.WIRELESS)
                    .accept(MaxtechStorage.id("universal_terminal"), new UniversalTerminalRecipe(new ShapelessRecipe("",
                            CraftingBookCategory.EQUIPMENT, new ItemStack(item),
                            NonNullList.of(Ingredient.EMPTY, Ingredient.of(SignalContent.WIRELESS_TERMINAL.get()),
                                    Ingredient.of(CraftingTabletContent.TABLET.get()),
                                    Ingredient.of(UplinkContent.POCKET_UPLINK.get())))),
                            null))
            .creativeTab().register();

    static {
        for (UniversalMode mode : UniversalMode.values()) {
            ModContent.CONTENT.translation(mode.key(), switch (mode) {
                case TERMINAL -> "Terminal";
                case CRAFTING -> "Crafting grid";
                case UPLINK -> "Uplink";
            });
        }
        ModContent.CONTENT.translation(INFO_KEY,
                "Crafted from a wireless terminal, a crafting tablet and a pocket uplink, it keeps their link, charge "
                        + "and settings; charge above one terminal's capacity is lost. Components bound to different networks do not craft. Use it to open the "
                        + "terminal; switch to the crafting grid or the uplink from the terminal's rail. Carried, it "
                        + "does the uplink's overflow and magnet work.");
    }

    private UniversalContent() {
    }

    /** Loads the class during mod construction and registers the switch payload. */
    public static void init() {
        UniversalSwitch.register();
    }
}
