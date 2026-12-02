package dev.silencebound.maxtech.storage.crafting.crafter;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.BlockEntry;
import dev.silencebound.maxtech.lib.content.BlockLoot;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The Crafter (B09 item 29; a Recipe Book worker since recipe book PR 6): block, block entity type, texts and recipe.
 * Its model comes from Storage's datagen ({@code CrafterModels}); its screen is {@link CrafterMenu}.
 */
public final class CrafterContent {
    /** Crafting tables by NeoForge's common tag. */
    private static final TagKey<Item> CRAFTING_TABLES = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "player_workstations/crafting_tables"));

    public static final BlockEntry<CrafterBlock, BlockItem> CRAFTER = ModContent.CONTENT
            .block("crafter", CrafterBlock::new)
            // Glass in front: neighbours keep their faces, and light reaches the item inside.
            .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion()
                    .pushReaction(PushReaction.BLOCK))
            .simpleItem().lang("Crafter").loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE)
            // A crafting table behind glass, a memory processor, an I/O processor for the network.
            .recipe((recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("PGP").pattern("MCO")
                    .pattern("PWP").define('P', MaterialTags.SIGNAL_ALLOY_PLATE)
                    .define('G', MaterialTags.component("display_glass"))
                    .define('M', MaterialTags.component("basic_memory_processor")).define('C', CRAFTING_TABLES)
                    .define('O', MaterialTags.component("basic_io_processor"))
                    .define('W', MaterialTags.component("insulated_copper_wire"))
                    .unlockedBy("has_basic_memory_processor",
                            recipes.has(MaterialTags.component("basic_memory_processor")))
                    .save(recipes.output()))
            .creativeTab().register();

    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<CrafterBlockEntity>> BLOCK_ENTITY = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.BLOCK_ENTITY_TYPE)
            .register("crafter", () -> new BlockEntityType<>(CrafterBlockEntity::new, Set.of(CRAFTER.get()), null));

    /** "Crafting: Stone Slab", at a glance while it crafts. */
    public static final String INFO_CRAFTING = info("crafting");
    /** "Crafts: 1 of 1 at once". */
    public static final String INFO_AT_ONCE = info("at_once");
    /** "Held up: the machine is full". */
    public static final String INFO_STUCK = info("stuck");

    /** The screen's hint below the counts. */
    public static final String GROUP_HINT = info("group_hint");

    static {
        ModContent.CONTENT.translation(INFO_CRAFTING, "Crafting: %s");
        ModContent.CONTENT.translation(INFO_AT_ONCE, "Crafts: %s of %s at once");
        ModContent.CONTENT.translation(INFO_STUCK, "Held up: %s");
        ModContent.CONTENT.translation(GROUP_HINT, "Its label is its group");
        ModContent.CONTENT.translation(statusKey(Worker.Status.IDLE), "Idle");
        ModContent.CONTENT.translation(statusKey(Worker.Status.BUSY), "Busy");
        ModContent.CONTENT.translation(statusKey(Worker.Status.STUCK), "Stuck");
    }

    /** The screen's line for {@code status}. */
    public static String statusKey(Worker.Status status) {
        return info("status." + status.name().toLowerCase(Locale.ROOT));
    }

    private CrafterContent() {
    }

    /** Loads the class during mod construction so the entries above are queued before registration runs. */
    public static void init() {
    }

    private static String info(String name) {
        return "info." + MaxtechStorage.MOD_ID + ".crafter." + name;
    }
}
