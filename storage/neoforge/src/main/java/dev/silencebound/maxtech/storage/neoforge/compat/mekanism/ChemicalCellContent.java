package dev.silencebound.maxtech.storage.neoforge.compat.mekanism;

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
 * The chemical cell type ({@code maxtech_storage:chemical}) and its controller chip. A chemical cell is built like a
 * fluid cell (the small one from the starter recipe, the others in the cell workbench, the same casings and memory
 * modules), {@code cells.chemicalMbPerByte} mB of chemical to a byte. Registered with or without Mekanism, so a world
 * keeps its chemical cells while Mekanism is removed: the type then has no kind and takes nothing, and the cells keep
 * their chemicals as unknown entries that reserve their saved bytes until Mekanism returns. The recipes load only with
 * Mekanism, which gives the osmium.
 */
public final class ChemicalCellContent {
    /** Mekanism's mod id. */
    public static final String MEKANISM = "mekanism";
    /** Lib's chemical kind ({@code lib.neoforge.compat.mekanism}), registered only with Mekanism. */
    public static final ResourceLocation KIND = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "mekanism_chemical");
    public static final TagKey<Item> CHEMICAL_CONTROLLER_CHIP_TAG = TagKey.create(Registries.ITEM,
            MaxtechStorage.id("chemical_controller_chip"));
    private static final TagKey<Item> OSMIUM_INGOTS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "ingots/osmium"));

    /**
     * Holds chemicals only. Lib registers its kinds during mod construction, which is over before registries fill, so
     * the kind is found here when Mekanism is loaded.
     */
    public static final RegistryEntry<CellType, CellType> TYPE = Registrars
            .create(MaxtechStorage.MOD_ID, CellTypes.REGISTRY_KEY)
            .register("chemical", () -> new ChemicalCellType(ResourceTypes.byId(KIND).orElse(UnknownResource.TYPE)));

    /** Like the fluid chip, with an osmium ingot for the bucket; also brings the small chemical cell's recipe. */
    public static final RegistryEntry<Item, ControllerChipItem> CHEMICAL_CONTROLLER_CHIP = ModContent.CONTENT
            .item("chemical_controller_chip", p -> new ControllerChipItem(p, TYPE.id()))
            .model(ItemModel.flat(MaxtechStorage.id("item/chemical_controller_chip"))).lang("Chemical Controller Chip")
            .tag(CHEMICAL_CONTROLLER_CHIP_TAG).recipe((recipes, item) -> {
                RecipeOutput withMekanism = recipes.output().withConditions(new ModLoadedCondition(MEKANISM));
                recipes.shapeless(RecipeCategory.MISC, item).requires(MaterialTags.component("basic_logic_processor"))
                        .requires(MaterialTags.component("basic_io_processor"))
                        .requires(MaterialTags.component("circuit_board")).requires(OSMIUM_INGOTS)
                        .unlockedBy("has_io_processor", recipes.has(MaterialTags.component("basic_io_processor")))
                        .save(withMekanism);
                CellContent.starterRecipe(recipes, withMekanism, CellContent.SMALL_STORAGE_CELL.get(), TYPE.id(),
                        CHEMICAL_CONTROLLER_CHIP_TAG, "small_chemical_storage_cell");
            }).creativeTab().register();

    static {
        ModContent.CONTENT.translation(CellTypes.translationKey(TYPE.id()), "Chemical");
        ModContent.CONTENT.translation(ChemicalCellType.NO_RADIOACTIVE_KEY, "No radioactive chemicals");
    }

    private ChemicalCellContent() {
    }

    /**
     * Loads the class during mod construction so the entries above are queued before registration runs; with Mekanism,
     * gives the universal cell the chemical kind's rate and keeps radioactive chemicals out of it too.
     */
    public static void init() {
        if (ModList.get().isLoaded(MEKANISM)) {
            CellResourceRules.register(KIND, StorageServerConfig.CELL_CHEMICAL_MB_PER_BYTE,
                    key -> ChemicalRadiation.radioactive(key.key()));
        }
    }
}
