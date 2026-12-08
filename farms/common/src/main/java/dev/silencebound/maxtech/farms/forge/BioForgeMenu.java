package dev.silencebound.maxtech.farms.forge;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.lib.api.menu.EnumValue;
import dev.silencebound.maxtech.farms.machine.MachineTabs;
import dev.silencebound.maxtech.lib.api.menu.IntValue;
import dev.silencebound.maxtech.lib.api.menu.LabelValue;
import dev.silencebound.maxtech.lib.api.menu.PortValue;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuItems;
import dev.silencebound.maxtech.lib.api.menu.MenuSlots;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.menu.ProgressValue;

/**
 * The bio-forge's screen: the two input slots over the flame and the biomass slot, the progress arrow, the result slot
 * and the byproduct slot, the status line with the smelts the fuel still gives, and the player's inventory.
 * Shift-clicked biomass goes to the fuel slot first, anything else to the inputs. Side tabs: Machine (redstone), Sides,
 * Label and Guide ({@link MachineTabs}); the forge has no hologram and nothing inside to draw. The handles are public
 * for tests.
 */
public final class BioForgeMenu {
    /** Lang key of the label over the inputs. */
    public static final String INPUTS_KEY = "gui.maxtech_farms.bio_forge.inputs";
    /** Lang key of the label over the byproduct slot. */
    public static final String BYPRODUCT_KEY = "gui.maxtech_farms.bio_forge.byproduct";
    /** Lang key of the fuel line, "Fuel: %s smelts". */
    public static final String FUEL_KEY = "gui.maxtech_farms.bio_forge.fuel";
    /** Lang key of the label over the inventory. */
    public static final String INVENTORY_KEY = "gui.maxtech_farms.bio_forge.inventory";

    public static final MenuSlots INPUTS;
    public static final MenuSlots FUEL;
    public static final MenuSlots RESULT;
    public static final MenuSlots BYPRODUCT;
    public static final ProgressValue BURN;
    public static final ProgressValue PROGRESS;
    public static final IntValue FUEL_SMELTS;
    public static final EnumValue<BioForgeStatus> STATUS;
    public static final MachineTabs.Machine MACHINE;
    public static final PortValue SIDES;
    public static final LabelValue LABEL;
    public static final MenuDefinition<BioForgeBlockEntity> MENU;

    static {
        Handles handles = new Handles();
        MENU = Menus.define(MaxtechFarms.MOD_ID, "bio_forge", BioForgeBlockEntity.class, m -> {
            MenuItems<BioForgeBlockEntity> items = m.items(BioForgeBlockEntity::slots, BioForgeBlockEntity.SHAPE);
            handles.inputs = m.slots(items, BioForgeBlockEntity.INPUT_FIRST,
                    BioForgeBlockEntity.INPUT_FIRST + BioForgeBlockEntity.INPUTS);
            handles.fuel = m.slots(items, BioForgeBlockEntity.FUEL, BioForgeBlockEntity.FUEL + 1);
            handles.result = m.slots(items, BioForgeBlockEntity.RESULT, BioForgeBlockEntity.RESULT + 1);
            handles.byproduct = m.slots(items, BioForgeBlockEntity.BYPRODUCT, BioForgeBlockEntity.SIZE);
            handles.burn = m.progress(BioForgeBlockEntity::burnLeft, BioForgeBlockEntity::burnTotal);
            handles.progress = m.progress(BioForgeBlockEntity::progress, BioForgeBlockEntity::progressTotal);
            handles.fuelSmelts = m.intValue(BioForgeBlockEntity::fuelSmelts);
            handles.status = m.enumValue(BioForgeStatus.class, BioForgeBlockEntity::status);
            handles.machine = MachineTabs.machineTab(m, BioForgeBlockEntity::redstone, null, null);
            handles.sides = m.port(BioForgeBlockEntity::port, ResourceTypes.ITEM);
            m.sidesTab(MachineTabs.SIDES_ORDER, handles.sides);
            handles.label = m.labelTab(MachineTabs.LABEL_ORDER, BioForgeBlockEntity::label,
                    BioForgeBlockEntity::setLabel);
            m.guideTab(MachineTabs.GUIDE_ORDER, MachineTabs.GUIDE, MachineTabs.guidePage("bio_forge"));
            m.shiftClick(handles.fuel, handles.inputs);
            m.theme(HubMenu.THEME);
            m.layout(Layout.column(Layout.row(Layout.column(Layout.SMALL_GAP, Layout.label(INPUTS_KEY, 2 * Layout.SLOT),
                    Layout.slots(handles.inputs, 2, 1), Layout.progress(handles.burn, Layout.ProgressShape.FLAME),
                    Layout.slots(handles.fuel, 1, 1)), Layout.progress(handles.progress, Layout.ProgressShape.ARROW),
                    Layout.slots(handles.result, 1, 1),
                    Layout.column(Layout.SMALL_GAP, Layout.label(BYPRODUCT_KEY, 3 * Layout.SLOT),
                            Layout.slots(handles.byproduct, 1, 1))),
                    Layout.row(Layout.status(handles.status, 100), Layout.value(handles.fuelSmelts, FUEL_KEY, 66)),
                    Layout.column(Layout.SMALL_GAP, Layout.label(INVENTORY_KEY, Layout.PLAYER_INVENTORY_WIDTH),
                            Layout.playerInventory())));
        });
        INPUTS = handles.inputs;
        FUEL = handles.fuel;
        RESULT = handles.result;
        BYPRODUCT = handles.byproduct;
        BURN = handles.burn;
        PROGRESS = handles.progress;
        FUEL_SMELTS = handles.fuelSmelts;
        STATUS = handles.status;
        MACHINE = handles.machine;
        SIDES = handles.sides;
        LABEL = handles.label;
    }

    private BioForgeMenu() {
    }

    /** The handles the definition's body makes, carried out of the lambda into the static fields. */
    @SuppressWarnings("NullAway.Init") // the body sets every field before the static initialiser reads them
    private static final class Handles {
        MenuSlots inputs;
        MenuSlots fuel;
        MenuSlots result;
        MenuSlots byproduct;
        ProgressValue burn;
        ProgressValue progress;
        IntValue fuelSmelts;
        EnumValue<BioForgeStatus> status;
        MachineTabs.Machine machine;
        PortValue sides;
        LabelValue label;
    }
}
