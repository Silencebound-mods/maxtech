package dev.silencebound.maxtech.storage.terminal.encoding;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.BlockEntry;
import dev.silencebound.maxtech.lib.content.BlockLoot;
import dev.silencebound.maxtech.lib.content.BlockModel;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.part.PartItem;
import dev.silencebound.maxtech.storage.part.PartType;
import dev.silencebound.maxtech.storage.part.PartTypes;
import dev.silencebound.maxtech.storage.registry.ModContent;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.List;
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
import net.minecraft.world.phys.AABB;

/**
 * The encoding terminal: a terminal that writes recipes straight into the network's Recipe Book, laid out like a
 * pattern encoding terminal without pattern items (owner 2026-12-04). Block, part, block entity type, menu type (the
 * terminal menu with its {@link EncodingPanel}), recipes and texts. The block is a storage terminal with a memory and a
 * logic processor; the block and part convert 1:1.
 */
public final class EncodingTerminalContent {
    public static final TagKey<Item> TERMINAL_TAG = MaterialTags.component("encoding_terminal");
    public static final TagKey<Item> TERMINAL_PART_TAG = MaterialTags.component("encoding_terminal_part");

    public static final String TITLE_KEY = key("title");
    public static final String CLEAR_KEY = key("clear");
    public static final String ITEM_SUBSTITUTES_KEY = key("item_substitutes");
    public static final String FLUID_SUBSTITUTES_KEY = key("fluid_substitutes");
    public static final String SUBSTITUTES_ON_KEY = key("substitutes.on");
    public static final String SUBSTITUTES_OFF_KEY = key("substitutes.off");
    public static final String ITEM_SUBSTITUTES_HINT_KEY = key("item_substitutes.hint");
    public static final String FLUID_SUBSTITUTES_HINT_KEY = key("fluid_substitutes.hint");
    public static final String SAVE_HINT_KEY = key("save.hint");
    public static final String MORE_KEY = key("more");
    public static final String MORE_HINT_KEY = key("more.hint");
    public static final String RUNS_ON_KEY = key("runs_on");
    public static final String NO_WORKER_KEY = key("no_worker");
    public static final String MODE_CRAFTING_KEY = key("mode.crafting");
    public static final String MODE_PROCESSING_KEY = key("mode.processing");
    public static final String MODE_SMITHING_KEY = key("mode.smithing");
    public static final String MODE_STONECUTTING_KEY = key("mode.stonecutting");
    public static final String HELP_KEY = key("help");
    public static final String BOOK_KEY = key("book");
    public static final String GHOST_HINT_KEY = key("ghost.hint");
    public static final String CYCLE_HINT_KEY = key("cycle.hint");
    public static final String INPUTS_CUT_KEY = key("inputs_cut");
    public static final String OUTPUTS_CUT_KEY = key("outputs_cut");
    public static final String RUNS_ON_LABEL_KEY = key("more.runs_on");
    public static final String PRIORITY_KEY = key("more.priority");
    public static final String AMOUNT_KEY = key("more.amount");
    public static final String OF_INPUT_KEY = key("more.of_input");
    public static final String OF_OUTPUT_KEY = key("more.of_output");
    public static final String NO_AMOUNT_KEY = key("more.no_amount");
    public static final String ENABLED_KEY = key("more.enabled");
    public static final String WORKER_DEFAULT_KEY = key("more.worker_default");
    public static final String WORKER_HINT_KEY = key("more.worker_hint");
    public static final String FLUID_HINT_KEY = key("ghost.fluid_hint");
    public static final String BOOK_HINT_KEY = key("book.hint");

    /** The recipe being written, kept on the dropped block or part and placed back with it. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<EncodingRecipe>> RECIPE = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.DATA_COMPONENT_TYPE)
            .register("encoding_recipe", () -> DataComponentType.<EncodingRecipe>builder()
                    .persistent(EncodingRecipe.CODEC).networkSynchronized(EncodingRecipe.STREAM_CODEC).build());

    public static final BlockEntry<EncodingTerminalBlock, BlockItem> TERMINAL = ModContent.CONTENT
            .block("encoding_terminal", EncodingTerminalBlock::new)
            .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(3.0F, 6.0F).sound(SoundType.METAL)).simpleItem()
            .model(BlockModel.orientable(MaxtechStorage.id("block/encoding_terminal_front"),
                    MaxtechStorage.id("block/terminal/bezel"), MaxtechStorage.id("block/terminal/bezel")))
            .lang("Encoding Terminal").loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE).itemTag(TERMINAL_TAG)
            .recipe((recipes, item) -> recipes.shapeless(RecipeCategory.MISC, item)
                    .requires(TerminalContent.TERMINAL_TAG).requires(MaterialTags.component("basic_memory_processor"))
                    .requires(MaterialTags.component("basic_logic_processor"))
                    .unlockedBy("has_terminal", recipes.has(TerminalContent.TERMINAL_TAG)).save(recipes.output()))
            .creativeTab().register();

    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<EncodingTerminalBlockEntity>> BLOCK_ENTITY = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.BLOCK_ENTITY_TYPE).register("encoding_terminal",
                    () -> new BlockEntityType<>(EncodingTerminalBlockEntity::new, Set.of(TERMINAL.get()), null));

    /** The encoding terminal as a part on a cable's face; Storage's model provider draws it. */
    public static final RegistryEntry<Item, PartItem> TERMINAL_PART_ITEM = ModContent.CONTENT
            .item("encoding_terminal_part", p -> new PartItem(p, () -> EncodingTerminalContent.TERMINAL_PART))
            .lang("Encoding Terminal Part").tag(TERMINAL_PART_TAG)
            .recipe((recipes, item) -> recipes.shapeless(RecipeCategory.MISC, item).requires(TERMINAL_TAG)
                    .unlockedBy("has_encoding_terminal", recipes.has(TERMINAL_TAG)).save(recipes.output()))
            .recipe((recipes, item) -> recipes.shapeless(RecipeCategory.MISC, TERMINAL.item().get())
                    .requires(TERMINAL_PART_TAG)
                    .unlockedBy("has_encoding_terminal_part", recipes.has(TERMINAL_PART_TAG))
                    .save(recipes.output(), MaxtechStorage.id("encoding_terminal_from_part")))
            .creativeTab().register();
    public static final PartType TERMINAL_PART = PartTypes.register(new PartType(MaxtechStorage.id("encoding_terminal"),
            TERMINAL_PART_ITEM, List.of(new AABB(2, 2, 0, 14, 14, 2)), EncodingTerminalPart::new));

    /** The terminal menu with the encoding panel; the loader's client setup gives it the encoding terminal screen. */
    public static final RegistryEntry<MenuType<?>, MenuType<TerminalMenu>> MENU = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.MENU)
            .register("encoding_terminal", () -> Platform.get().menus().menuType(TerminalMenu::fromNetworkEncoding));

    static {
        ModContent.CONTENT.translation(TITLE_KEY, "Terminal");
        ModContent.CONTENT.translation(CLEAR_KEY, "Clear the recipe");
        ModContent.CONTENT.translation(ITEM_SUBSTITUTES_KEY, "Item substitutes: %s");
        ModContent.CONTENT.translation(FLUID_SUBSTITUTES_KEY, "Fluid substitutes: %s");
        ModContent.CONTENT.translation(SUBSTITUTES_ON_KEY, "on");
        ModContent.CONTENT.translation(SUBSTITUTES_OFF_KEY, "off");
        ModContent.CONTENT.translation(ITEM_SUBSTITUTES_HINT_KEY, "Any item of the same tag");
        ModContent.CONTENT.translation(FLUID_SUBSTITUTES_HINT_KEY, "Any fluid of the same tag");
        ModContent.CONTENT.translation(SAVE_HINT_KEY, "Save to the network's Recipe Book");
        ModContent.CONTENT.translation(MORE_KEY, "More");
        ModContent.CONTENT.translation(MORE_HINT_KEY, "Priority, amount, worker");
        ModContent.CONTENT.translation(RUNS_ON_KEY, "Runs on: %s");
        ModContent.CONTENT.translation(NO_WORKER_KEY, "No machine");
        ModContent.CONTENT.translation(MODE_CRAFTING_KEY, "Crafting");
        ModContent.CONTENT.translation(MODE_PROCESSING_KEY, "Processing");
        ModContent.CONTENT.translation(MODE_SMITHING_KEY, "Smithing");
        ModContent.CONTENT.translation(MODE_STONECUTTING_KEY, "Stonecutting");
        ModContent.CONTENT.translation(HELP_KEY, "Help");
        ModContent.CONTENT.translation(BOOK_KEY, "Recipe Book");
        ModContent.CONTENT.translation(GHOST_HINT_KEY,
                "Click with an item to set it (right-click: one); click empty-handed to clear. Your items stay.");
        ModContent.CONTENT.translation(CYCLE_HINT_KEY, "Click: next recipe, right-click: previous");
        ModContent.CONTENT.translation(INPUTS_CUT_KEY, "Only the first 9 inputs were taken: the grid holds 9");
        ModContent.CONTENT.translation(OUTPUTS_CUT_KEY, "Only the first 3 outputs were taken: the panel holds 3");
        ModContent.CONTENT.translation(RUNS_ON_LABEL_KEY, "Runs on");
        ModContent.CONTENT.translation(PRIORITY_KEY, "Priority");
        ModContent.CONTENT.translation(AMOUNT_KEY, "Amount");
        ModContent.CONTENT.translation(OF_INPUT_KEY, "of input %s");
        ModContent.CONTENT.translation(OF_OUTPUT_KEY, "of output %s");
        ModContent.CONTENT.translation(NO_AMOUNT_KEY, "Click a filled processing cell");
        ModContent.CONTENT.translation(ENABLED_KEY, "Enabled");
        ModContent.CONTENT.translation(WORKER_DEFAULT_KEY, "Default: %s");
        ModContent.CONTENT.translation(WORKER_HINT_KEY, "Click: next, right-click: previous");
        ModContent.CONTENT.translation(FLUID_HINT_KEY, "Shift-click with a bucket or tank: its fluid");
        ModContent.CONTENT.translation(BOOK_HINT_KEY, "Browse and manage the saved recipes");
    }

    private EncodingTerminalContent() {
    }

    /** Loads the class during mod construction so the entries above are queued before registration runs. */
    public static void init() {
        EncodingPayloads.init();
    }

    private static String key(String name) {
        return "gui." + MaxtechStorage.MOD_ID + ".encoding_terminal." + name;
    }
}
