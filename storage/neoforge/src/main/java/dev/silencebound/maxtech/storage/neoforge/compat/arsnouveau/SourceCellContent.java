package dev.silencebound.maxtech.storage.neoforge.compat.arsnouveau;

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
 * The Source cell type ({@code maxtech_storage:source}) and its controller chip. A Source cell is built like a chemical
 * cell (the small one from the starter recipe, the others in the cell workbench), {@code cells.sourcePerByte} Source to
 * a byte. Registered with or without Ars Nouveau, so a world keeps its Source cells while Ars is removed: the type then
 * has no kind and takes nothing, and the cells keep their Source as unknown entries until Ars returns. The recipes load
 * only with Ars Nouveau, which gives the Source gem. Names none of Ars' classes.
 */
public final class SourceCellContent {
    /** Ars Nouveau's mod id. */
    public static final String ARS_NOUVEAU = "ars_nouveau";
    /** Lib's Source type ({@code lib.neoforge.compat.arsnouveau}), registered only with Ars Nouveau. */
    public static final ResourceLocation KIND = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "ars_source");
    public static final TagKey<Item> SOURCE_CONTROLLER_CHIP_TAG = TagKey.create(Registries.ITEM,
            MaxtechStorage.id("source_controller_chip"));
    private static final TagKey<Item> SOURCE_GEMS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "gems/source"));

    /** Holds Source only; Lib registers its types during mod construction, before registries fill. */
    public static final RegistryEntry<CellType, CellType> TYPE = Registrars
            .create(MaxtechStorage.MOD_ID, CellTypes.REGISTRY_KEY)
            .register("source", () -> new CellType(ResourceTypes.byId(KIND).orElse(UnknownResource.TYPE),
                    StorageServerConfig.CELL_SOURCE_PER_BYTE));

    /** Like the chemical chip, with a Source gem; also brings the small Source cell's recipe. */
    public static final RegistryEntry<Item, ControllerChipItem> SOURCE_CONTROLLER_CHIP = ModContent.CONTENT
            .item("source_controller_chip", p -> new ControllerChipItem(p, TYPE.id()))
            .model(ItemModel.flat(MaxtechStorage.id("item/source_controller_chip"))).lang("Source Controller Chip")
            .tag(SOURCE_CONTROLLER_CHIP_TAG).recipe((recipes, item) -> {
                RecipeOutput withArs = recipes.output().withConditions(new ModLoadedCondition(ARS_NOUVEAU));
                recipes.shapeless(RecipeCategory.MISC, item).requires(MaterialTags.component("basic_logic_processor"))
                        .requires(MaterialTags.component("basic_io_processor"))
                        .requires(MaterialTags.component("circuit_board")).requires(SOURCE_GEMS)
                        .unlockedBy("has_io_processor", recipes.has(MaterialTags.component("basic_io_processor")))
                        .save(withArs);
                CellContent.starterRecipe(recipes, withArs, CellContent.SMALL_STORAGE_CELL.get(), TYPE.id(),
                        SOURCE_CONTROLLER_CHIP_TAG, "small_source_storage_cell");
            }).creativeTab().register();

    static {
        ModContent.CONTENT.translation(CellTypes.translationKey(TYPE.id()), "Source");
    }

    private SourceCellContent() {
    }

    /**
     * Loads the class during mod construction so the entries above are queued before registration runs; with Ars
     * Nouveau, gives the universal cell the Source type's rate.
     */
    public static void init() {
        if (ModList.get().isLoaded(ARS_NOUVEAU)) {
            CellResourceRules.register(KIND, StorageServerConfig.CELL_SOURCE_PER_BYTE, key -> false);
        }
    }
}
