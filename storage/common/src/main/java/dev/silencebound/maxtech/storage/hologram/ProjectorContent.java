package dev.silencebound.maxtech.storage.hologram;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.BlockEntry;
import dev.silencebound.maxtech.lib.content.BlockLoot;
import dev.silencebound.maxtech.lib.content.BlockModel;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import java.util.Set;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;

/**
 * Hologram projectors (owner decisions 2026-12-03, {@code holograms-design.md}): the basic projector (panels up to 3 x
 * 3 blocks) and the advanced one (up to 8 x 8), their block entity type, the projection settings component, the
 * projection screen and its texts. Both are craftable at once; they project only for teams with the Holographic
 * Displays research ({@code hologram_projector} unlock). This area's own registrars keep the shared
 * {@code ModDataComponents} and {@code ModMenus} untouched.
 */
public final class ProjectorContent {
    public static final TagKey<Item> BASIC_TAG = MaterialTags.component("hologram_projector");
    public static final TagKey<Item> ADVANCED_TAG = MaterialTags.component("advanced_hologram_projector");
    /** The largest panel side of each projector on its own, in blocks (owner 2026-12-03). */
    public static final int BASIC_SIZE = 3;
    public static final int ADVANCED_SIZE = 8;

    private static final Registrar<DataComponentType<?>> COMPONENTS = Registrars.create(MaxtechStorage.MOD_ID,
            Registries.DATA_COMPONENT_TYPE);

    /** Where a projector's panel floats, kept when it is broken; left out while it is the default. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<ProjectorSettings>> SETTINGS = COMPONENTS
            .register("projector_settings",
                    () -> DataComponentType.<ProjectorSettings>builder().persistent(ProjectorSettings.CODEC).build());

    /** A projector's pages while it has more than one ({@link ProjectorPages}), kept when it is broken. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<ProjectorPages>> PAGES = COMPONENTS
            .register("projector_pages",
                    () -> DataComponentType.<ProjectorPages>builder().persistent(ProjectorPages.CODEC).build());

    /** The projection screen: size, placement, look, grouping and the way to the content settings. */
    public static final RegistryEntry<MenuType<?>, MenuType<ProjectorMenu>> MENU = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.MENU)
            .register("hologram_projector", () -> Platform.get().menus().menuType(ProjectorMenu::fromNetwork));

    public static final BlockEntry<HologramProjectorBlock, BlockItem> BASIC = ModContent.CONTENT
            .block("hologram_projector", p -> new HologramProjectorBlock(p, BASIC_SIZE))
            .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(2.0F, 6.0F).sound(SoundType.METAL)).simpleItem()
            .model(BlockModel.orientable(MaxtechStorage.id("block/hologram/front"),
                    MaxtechStorage.id("block/hologram/side"), MaxtechStorage.id("block/hologram/emitter_tier_1")))
            .lang("Hologram Projector").loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE).itemTag(BASIC_TAG)
            // A display panel's screen, thrown by lumen quartz lenses and driven by an advanced signal processor.
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.REDSTONE, item).pattern("QGQ").pattern("PDP")
                    .pattern("PSP").define('Q', MaterialTags.LUMEN_QUARTZ)
                    .define('G', MaterialTags.component("display_glass")).define('D', DisplayContent.PANEL_TAG)
                    .define('S', MaterialTags.component("advanced_signal_processor"))
                    .define('P', MaterialTags.SIGNAL_ALLOY_PLATE)
                    .unlockedBy("has_display_panel", recipes.has(DisplayContent.PANEL_TAG)).save(recipes.output()))
            .creativeTab().register();

    public static final BlockEntry<HologramProjectorBlock, BlockItem> ADVANCED = ModContent.CONTENT
            .block("advanced_hologram_projector", p -> new HologramProjectorBlock(p, ADVANCED_SIZE))
            .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(2.0F, 6.0F).sound(SoundType.METAL)).simpleItem()
            .model(BlockModel.orientable(MaxtechStorage.id("block/hologram/front"),
                    MaxtechStorage.id("block/hologram/side"), MaxtechStorage.id("block/hologram/emitter_tier_2")))
            .lang("Advanced Hologram Projector").loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .itemTag(ADVANCED_TAG)
            // The basic projector with a data crystal lens and capacitors for the larger panel.
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.REDSTONE, item).pattern(" C ").pattern("TBT")
                    .pattern("PSP").define('C', MaterialTags.DATA_CRYSTAL).define('B', BASIC_TAG)
                    .define('T', MaterialTags.component("tantalum_capacitor"))
                    .define('S', MaterialTags.component("advanced_signal_processor"))
                    .define('P', MaterialTags.SIGNAL_ALLOY_PLATE)
                    .unlockedBy("has_hologram_projector", recipes.has(BASIC_TAG)).save(recipes.output()))
            .creativeTab().register();

    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<HologramProjectorBlockEntity>> BLOCK_ENTITY = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.BLOCK_ENTITY_TYPE)
            .register("hologram_projector", () -> new BlockEntityType<>(HologramProjectorBlockEntity::new,
                    Set.of(BASIC.get(), ADVANCED.get()), null));

    /** Overlay lines. */
    public static final String LIT_KEY = key("info.lit");
    public static final String DARK_KEY = key("info.dark");
    public static final String SIZE_KEY = key("info.size");
    public static final String DRAW_KEY = key("info.draw");
    /** Projection screen lines and buttons. */
    public static final String WIDTH_KEY = key("width");
    public static final String HEIGHT_KEY = key("height");
    public static final String OFFSET_X_KEY = key("offset_x");
    public static final String OFFSET_Y_KEY = key("offset_y");
    public static final String DISTANCE_KEY = key("distance");
    public static final String YAW_KEY = key("yaw");
    public static final String TILT_KEY = key("tilt");
    public static final String NEAR_RANGE_KEY = key("near_range");
    public static final String DEGREES_KEY = key("degrees");
    public static final String FACE_PLAYER_KEY = key("face_player");
    public static final String FIXED_KEY = key("fixed");
    public static final String SCANLINES_KEY = key("scanlines");
    public static final String PLAIN_KEY = key("plain");
    public static final String MERGED_KEY = key("merged");
    public static final String ALONE_KEY = key("alone");
    public static final String COLOUR_KEY = key("colour");
    public static final String CONTENT_KEY = key("content");
    public static final String GROUP_KEY = key("group");
    public static final String ENERGY_KEY = key("energy");
    public static final String STEP_TIP_KEY = key("step_tip");
    public static final String STYLE_TIP_KEY = key("style_tip");
    public static final String PAGE_KEY = key("page");
    public static final String PRESS_KEY = key("press");
    public static final String PRESS_TIP_KEY = key("press_tip");
    /** The message a refused button press shows. */
    public static final String PRESS_DENIED_KEY = "message.maxtech_storage.hologram.press_denied";
    public static final String PAGE_ADD_TIP_KEY = key("page_add_tip");
    public static final String PAGE_REMOVE_TIP_KEY = key("page_remove_tip");

    static {
        for (ProjectionStyle style : ProjectionStyle.values()) {
            ModContent.CONTENT.translation(style.translationKey(), switch (style) {
                case PANEL -> "Panel";
                case ITEM -> "Spinning item";
                case CHART -> "3D bar chart";
                case BUTTON -> "Button";
            });
        }
        ModContent.CONTENT.translation(LIT_KEY, "Projecting");
        ModContent.CONTENT.translation(DARK_KEY, "Dark: no network energy or research");
        ModContent.CONTENT.translation(SIZE_KEY, "Panel %s x %s blocks from %s projectors");
        ModContent.CONTENT.translation(DRAW_KEY, "Draws %s MU/s");
        ModContent.CONTENT.translation(WIDTH_KEY, "Width");
        ModContent.CONTENT.translation(HEIGHT_KEY, "Height");
        ModContent.CONTENT.translation(OFFSET_X_KEY, "Offset X");
        ModContent.CONTENT.translation(OFFSET_Y_KEY, "Offset Y");
        ModContent.CONTENT.translation(DISTANCE_KEY, "Distance");
        ModContent.CONTENT.translation(YAW_KEY, "Rotation");
        ModContent.CONTENT.translation(TILT_KEY, "Tilt");
        ModContent.CONTENT.translation(NEAR_RANGE_KEY, "Player near");
        ModContent.CONTENT.translation(DEGREES_KEY, "%s°");
        ModContent.CONTENT.translation(FACE_PLAYER_KEY, "Faces the player");
        ModContent.CONTENT.translation(FIXED_KEY, "Fixed angle");
        ModContent.CONTENT.translation(SCANLINES_KEY, "Scanlines");
        ModContent.CONTENT.translation(PLAIN_KEY, "No scanlines");
        ModContent.CONTENT.translation(MERGED_KEY, "Merges with neighbours");
        ModContent.CONTENT.translation(ALONE_KEY, "Stands alone");
        ModContent.CONTENT.translation(COLOUR_KEY, "Colour");
        ModContent.CONTENT.translation(CONTENT_KEY, "Content...");
        ModContent.CONTENT.translation(GROUP_KEY, "%s x %s projectors, panel up to %s x %s");
        ModContent.CONTENT.translation(ENERGY_KEY, "Draws %s MU/s of network energy");
        ModContent.CONTENT.translation(STEP_TIP_KEY, "Sneak-click for larger steps");
        ModContent.CONTENT.translation(PAGE_KEY, "Page");
        ModContent.CONTENT.translation(PRESS_KEY, "Press needs: %s");
        ModContent.CONTENT.translation(PRESS_TIP_KEY,
                "The access a player needs on the network to press this button. A press starts logic rules that act with the owner's authority, so keep it high.");
        ModContent.CONTENT.translation(PRESS_DENIED_KEY, "You need more access to this network to press this button");
        ModContent.CONTENT.translation(PAGE_ADD_TIP_KEY,
                "Adds a page after the last, a copy of this one. Logic's Set page picks the page shown.");
        ModContent.CONTENT.translation(PAGE_REMOVE_TIP_KEY, "Removes this page");
        ModContent.CONTENT.translation(STYLE_TIP_KEY,
                "Panel: what a display shows. Spinning item: the item it shows, turning, with its value. 3D bar chart: its top items or its recent values as columns. Button: a panel whose click starts logic rules.");
    }

    static {
        ProjectorClicks.register();
    }

    private ProjectorContent() {
    }

    private static String key(String name) {
        return "gui." + MaxtechStorage.MOD_ID + ".hologram." + name;
    }

    /** Loads the class, which registers its entries. */
    public static void init() {
    }
}
