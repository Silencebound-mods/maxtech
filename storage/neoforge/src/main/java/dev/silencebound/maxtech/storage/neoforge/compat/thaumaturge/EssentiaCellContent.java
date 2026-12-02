package dev.silencebound.maxtech.storage.neoforge.compat.thaumaturge;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellResourceRules;
import dev.silencebound.maxtech.storage.cell.CellType;
import dev.silencebound.maxtech.storage.cell.CellTypes;
import dev.silencebound.maxtech.storage.cell.ControllerChipItem;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.conditions.ModLoadedCondition;

/**
 * The essentia cell type ({@code maxtech_storage:essentia}) and its controller chip. An essentia cell is built like a
 * chemical cell (the small one from the starter recipe, the others in the cell workbench),
 * {@code cells.essentiaPerByte} essentia to a byte, any aspect. Registered with or without Thaumaturge, so a world
 * keeps its essentia cells while Thaumaturge is removed: the type then has no kind and takes nothing, and the cells
 * keep their essentia as unknown entries until it returns. The recipes load only with Thaumaturge, which gives the
 * amber. Names none of Thaumaturge's classes.
 */
public final class EssentiaCellContent {
    /** Thaumaturge's mod id. */
    public static final String THAUMATURGE = "thaumaturge";
    /** Lib's essentia type ({@code lib.neoforge.compat.thaumaturge}), registered only with Thaumaturge. */
    public static final ResourceLocation KIND = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "thaumaturge_essentia");
    public static final TagKey<Item> ESSENTIA_CONTROLLER_CHIP_TAG = TagKey.create(Registries.ITEM,
            MaxtechStorage.id("essentia_controller_chip"));
    private static final TagKey<Item> AMBER_GEMS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "gems/amber"));

    /** Holds essentia only; Lib registers its types during mod construction, before registries fill. */
    public static final RegistryEntry<CellType, CellType> TYPE = Registrars
            .create(MaxtechStorage.MOD_ID, CellTypes.REGISTRY_KEY)
            .register("essentia", () -> new CellType(ResourceTypes.byId(KIND).orElse(UnknownResource.TYPE),
                    StorageServerConfig.CELL_ESSENTIA_PER_BYTE));

    /** Like the chemical chip, with amber; also brings the small essentia cell's recipe. */
    public static final RegistryEntry<Item, ControllerChipItem> ESSENTIA_CONTROLLER_CHIP = ModContent.CONTENT
            .item("essentia_controller_chip", p -> new ControllerChipItem(p, TYPE.id()))
            .model(ItemModel.flat(MaxtechStorage.id("item/essentia_controller_chip"))).lang("Essentia Controller Chip")
            .tag(ESSENTIA_CONTROLLER_CHIP_TAG).recipe((recipes, item) -> {
                RecipeOutput withThaumaturge = recipes.output().withConditions(new ModLoadedCondition(THAUMATURGE));
                recipes.shapeless(RecipeCategory.MISC, item).requires(MaterialTags.component("basic_logic_processor"))
                        .requires(MaterialTags.component("basic_io_processor"))
                        .requires(MaterialTags.component("circuit_board")).requires(AMBER_GEMS)
                        .unlockedBy("has_io_processor", recipes.has(MaterialTags.component("basic_io_processor")))
                        .save(withThaumaturge);
                CellContent.starterRecipe(recipes, withThaumaturge, CellContent.SMALL_STORAGE_CELL.get(), TYPE.id(),
                        ESSENTIA_CONTROLLER_CHIP_TAG, "small_essentia_storage_cell");
            }).creativeTab().register();

    static {
        ModContent.CONTENT.translation(CellTypes.translationKey(TYPE.id()), "Essentia");
    }

    private EssentiaCellContent() {
    }

    /**
     * Loads the class during mod construction so the entries above are queued before registration runs; with
     * Thaumaturge, gives the universal cell the essentia type's rate.
     */
    public static void init() {
        if (ModList.get().isLoaded(THAUMATURGE)) {
            CellResourceRules.register(KIND, StorageServerConfig.CELL_ESSENTIA_PER_BYTE, key -> false);
        }
    }
}
