package dev.silencebound.maxtech.farms.mixer;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.machine.MachineStatus;
import dev.silencebound.maxtech.lib.api.menu.EnergyValue;
import dev.silencebound.maxtech.lib.api.menu.EnumValue;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuItems;
import dev.silencebound.maxtech.lib.api.menu.MenuSlots;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.menu.ProgressValue;
import dev.silencebound.maxtech.lib.api.menu.TankValue;

/**
 * The mixer's screen: water tank, bone meal slot, progress arrow, medium tank and the MU bar, the process's status line
 * and the player's inventory. A click on a tank with a fluid container fills or empties it, so canisters are filled
 * from the medium tank here. The handles are public for tests.
 */
public final class MixerMenu {
    /** Lang key of the label over the inventory. */
    public static final String INVENTORY_KEY = "gui.maxtech_farms.mixer.inventory";

    private static final int MACHINE_HEIGHT = 3 * Layout.SLOT;
    private static final ItemSlots.Builder SHAPE = ItemSlots.builder(1).input(MixerBlockEntity.INPUT, 1);

    public static final TankValue WATER;
    public static final TankValue MEDIUM;
    public static final EnergyValue ENERGY;
    public static final ProgressValue PROGRESS;
    public static final EnumValue<MachineStatus> STATUS;
    public static final MenuSlots INPUT;
    public static final MenuDefinition<MixerBlockEntity> MENU;

    static {
        Handles handles = new Handles();
        MENU = Menus.define(MaxtechFarms.MOD_ID, "mixer", MixerBlockEntity.class, m -> {
            MenuItems<MixerBlockEntity> items = m.items(MixerBlockEntity::slots, SHAPE);
            handles.input = m.slots(items, MixerBlockEntity.INPUT, 1);
            handles.water = m.tank(MixerBlockEntity::water);
            handles.medium = m.tank(MixerBlockEntity::medium);
            handles.energy = m.energy(MixerBlockEntity::energy);
            handles.progress = m.progress(mixer -> mixer.process().progress(),
                    mixer -> mixer.process().progressTotal());
            handles.status = m.enumValue(MachineStatus.class, mixer -> mixer.process().status());
            m.shiftClick(handles.input);
            m.theme(HubMenu.THEME);
            m.layout(Layout.column(
                    Layout.row(Layout.tank(handles.water, Layout.SLOT, MACHINE_HEIGHT),
                            Layout.column(Layout.SMALL_GAP, Layout.slots(handles.input, 1, 1),
                                    Layout.progress(handles.progress, Layout.ProgressShape.ARROW)),
                            Layout.tank(handles.medium, Layout.SLOT, MACHINE_HEIGHT),
                            Layout.energy(handles.energy, MACHINE_HEIGHT)),
                    Layout.status(handles.status, 4 * Layout.SLOT + 2 * Layout.GAP), Layout.column(Layout.SMALL_GAP,
                            Layout.label(INVENTORY_KEY, Layout.PLAYER_INVENTORY_WIDTH), Layout.playerInventory())));
        });
        WATER = handles.water;
        MEDIUM = handles.medium;
        ENERGY = handles.energy;
        PROGRESS = handles.progress;
        STATUS = handles.status;
        INPUT = handles.input;
    }

    private MixerMenu() {
    }

    /** The handles the definition's body makes, carried out of the lambda into the static fields. */
    @SuppressWarnings("NullAway.Init") // the body sets every field before the static initialiser reads them
    private static final class Handles {
        TankValue water;
        TankValue medium;
        EnergyValue energy;
        ProgressValue progress;
        EnumValue<MachineStatus> status;
        MenuSlots input;
    }
}
