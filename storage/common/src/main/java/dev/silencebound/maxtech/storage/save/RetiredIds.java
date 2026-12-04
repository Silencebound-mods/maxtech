package dev.silencebound.maxtech.storage.save;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * Block and item ids that were retired and now name another entry. The loader adds each pair as a registry alias for
 * both blocks and items on every start, so a placed block of an old world loads as the new block (block state
 * properties the new block lacks are dropped, missing ones take their default), and an old item in an inventory, a
 * container or a storage cell loads as the new item with its count. Aliases are followed only while the old id is not
 * registered itself, so a retired entry must also be removed from the registries.
 */
public final class RetiredIds {
    /**
     * The controller capacitor bank folded into the energy cells (M7R item 5): it is a tier-1 energy cell now. Its FE
     * share moves from the controller into the cell on the controller's first fill
     * ({@link StorageSaveFormats#CAPACITOR_BANKS_TO_CELLS}).
     */
    public static final ResourceLocation CAPACITOR_BANK = id("controller_capacitor_bank");

    /** Retired id to the id that replaces it, for blocks and items alike. */
    public static final Map<ResourceLocation, ResourceLocation> BLOCKS_AND_ITEMS = Map.of(CAPACITOR_BANK,
            id("energy_cell_tier_1"));

    /** Storage's cable layer became Lib's ({@code maxtech_lib:conduit_layer}, Lib 0.32.0); items only. */
    public static final ResourceLocation CABLE_LAYER = id("cable_layer");

    /** The blueprint card became the settings card (2026-12); its component keeps the id {@code blueprint}. */
    public static final ResourceLocation BLUEPRINT_CARD = id("blueprint_card");

    /** The setup blueprint became the blueprint (2026-12); its components keep their ids. */
    public static final ResourceLocation SETUP_BLUEPRINT = id("setup_blueprint");

    /** Retired item ids that name an item only (no block), to their replacements. */
    public static final Map<ResourceLocation, ResourceLocation> ITEMS = Map.of(CABLE_LAYER, lib("conduit_layer"),
            BLUEPRINT_CARD, id("settings_card"), SETUP_BLUEPRINT, id("blueprint"));

    /**
     * Retired data component ids to the components that replaced them, so an old cable layer keeps its picked cable,
     * colour and start. Its charge stays in Storage's {@code layer_energy}.
     */
    public static final Map<ResourceLocation, ResourceLocation> COMPONENTS = Map.of(id("layer_cable"),
            lib("conduit_layer_conduit"), id("layer_colour"), lib("conduit_layer_colour"), id("layer_start"),
            lib("conduit_layer_start"));

    private RetiredIds() {
    }

    private static ResourceLocation lib(String path) {
        return ResourceLocation.fromNamespaceAndPath("maxtech_lib", path);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("maxtech_storage", path);
    }
}
