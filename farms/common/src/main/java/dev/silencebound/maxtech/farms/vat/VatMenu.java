package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.menu.EnumValue;
import dev.silencebound.maxtech.lib.api.menu.FilterValue;
import dev.silencebound.maxtech.lib.api.menu.IntValue;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuItems;
import dev.silencebound.maxtech.lib.api.menu.MenuSlots;
import dev.silencebound.maxtech.lib.api.menu.Menus;

/**
 * The gel vat's screen: the specimen slot, the four upgrade slots, the drop filter (items and tags, allow or deny), the
 * status line, the specimen's danger class, chance, cycle time and cost per cycle, and the player's inventory.
 * Shift-clicked stacks go to the specimen slot. The handles are public for tests.
 */
public final class VatMenu {
    public static final String SPECIMEN_KEY = "gui.maxtech_farms.gel_vat.specimen";
    public static final String UPGRADES_KEY = "gui.maxtech_farms.gel_vat.upgrades";
    public static final String FILTER_KEY = "gui.maxtech_farms.gel_vat.filter";
    public static final String CHANCE_KEY = "gui.maxtech_farms.gel_vat.chance";
    public static final String CYCLE_KEY = "gui.maxtech_farms.gel_vat.cycle";
    public static final String NUTRIENT_KEY = "gui.maxtech_farms.gel_vat.nutrient";
    public static final String MU_KEY = "gui.maxtech_farms.gel_vat.mu";
    public static final String INVENTORY_KEY = "gui.maxtech_farms.gel_vat.inventory";

    private static final int SLOT_COLUMN = GelVatBlockEntity.UPGRADES * Layout.SLOT;
    private static final int FILTER_COLUMNS = 4;
    private static final int INFO_WIDTH = 136;

    public static final MenuSlots SPECIMEN;
    public static final MenuSlots UPGRADES;
    public static final FilterValue FILTER;
    public static final EnumValue<VatStatus> STATUS;
    public static final EnumValue<VatClassLine> CLASS;
    /** 1 while the vat holds a specimen it can roll, else 0: the number lines show only then. */
    public static final IntValue CULTURING;
    public static final IntValue CHANCE_PERCENT;
    public static final IntValue CYCLE_SECONDS;
    public static final IntValue NUTRIENT;
    public static final IntValue MU;
    public static final MenuDefinition<GelVatBlockEntity> MENU;

    static {
        Handles h = new Handles();
        MENU = Menus.define(MaxtechFarms.MOD_ID, "gel_vat", GelVatBlockEntity.class, m -> {
            MenuItems<GelVatBlockEntity> items = m.items(GelVatBlockEntity::slots, GelVatBlockEntity.SHAPE);
            h.specimen = m.slots(items, GelVatBlockEntity.SPECIMEN, GelVatBlockEntity.SPECIMEN + 1);
            h.upgrades = m.slots(items, GelVatBlockEntity.UPGRADE_FIRST, GelVatBlockEntity.SIZE);
            h.filter = m.filter(GelVatBlockEntity.FILTER_SLOTS, GelVatBlockEntity.FILTER_TAGS,
                    GelVatBlockEntity::filter, GelVatBlockEntity::setFilter);
            h.status = m.enumValue(VatStatus.class, VatStatus::of);
            h.dangerClass = m.enumValue(VatClassLine.class, vat -> VatClassLine.of(vat.dangerClass()));
            h.culturing = m.intValue(vat -> vat.dangerClass() == null ? 0 : 1);
            h.chance = m.intValue(VatMenu::chancePercent);
            h.cycle = m.intValue(VatMenu::cycleSeconds);
            h.nutrient = m.intValue(vat -> (int) Math.min(Integer.MAX_VALUE, nutrient(vat)));
            h.mu = m.intValue(vat -> (int) Math.min(Integer.MAX_VALUE, mu(vat)));
            m.shiftClick(h.specimen);
            m.theme(HubMenu.THEME);
            m.layout(Layout.column(
                    Layout.row(
                            Layout.column(Layout.SMALL_GAP, Layout.label(SPECIMEN_KEY, SLOT_COLUMN),
                                    Layout.slots(h.specimen, 1, 1), Layout.label(UPGRADES_KEY, SLOT_COLUMN),
                                    Layout.slots(h.upgrades, GelVatBlockEntity.UPGRADES, 1)),
                            Layout.column(Layout.SMALL_GAP, Layout.label(FILTER_KEY, FILTER_COLUMNS * Layout.SLOT),
                                    Layout.filter(h.filter, FILTER_COLUMNS)),
                            Layout.column(Layout.SMALL_GAP, Layout.status(h.status, INFO_WIDTH),
                                    Layout.status(h.dangerClass, INFO_WIDTH),
                                    Layout.value(h.chance, CHANCE_KEY, INFO_WIDTH, h.culturing),
                                    Layout.value(h.cycle, CYCLE_KEY, INFO_WIDTH, h.culturing),
                                    Layout.value(h.nutrient, NUTRIENT_KEY, INFO_WIDTH, h.culturing),
                                    Layout.value(h.mu, MU_KEY, INFO_WIDTH, h.culturing))),
                    Layout.column(Layout.SMALL_GAP, Layout.label(INVENTORY_KEY, Layout.PLAYER_INVENTORY_WIDTH),
                            Layout.playerInventory())));
        });
        SPECIMEN = h.specimen;
        UPGRADES = h.upgrades;
        FILTER = h.filter;
        STATUS = h.status;
        CLASS = h.dangerClass;
        CULTURING = h.culturing;
        CHANCE_PERCENT = h.chance;
        CYCLE_SECONDS = h.cycle;
        NUTRIENT = h.nutrient;
        MU = h.mu;
    }

    private VatMenu() {
    }

    /** The chance a cycle of {@code vat}'s specimen succeeds, in whole percent rounded down; 0 for none. */
    static int chancePercent(GelVatBlockEntity vat) {
        DangerClass danger = vat.dangerClass();
        return danger == null ? 0 : CycleNumbers.chance(vat.generation(), danger) * 100 / SuccessCurve.CERTAIN;
    }

    /** One cycle of {@code vat}'s specimen in seconds, rounded to the nearest; 0 for none. */
    static int cycleSeconds(GelVatBlockEntity vat) {
        DangerClass danger = vat.dangerClass();
        return danger == null ? 0 : (CycleNumbers.cycleTicks(danger) + 10) / 20;
    }

    private static long nutrient(GelVatBlockEntity vat) {
        DangerClass danger = vat.dangerClass();
        return danger == null ? 0 : CycleNumbers.nutrientPerCycle(danger);
    }

    private static long mu(GelVatBlockEntity vat) {
        DangerClass danger = vat.dangerClass();
        return danger == null ? 0 : CycleNumbers.muPerCycle(danger);
    }

    /** The handles the definition's body makes, carried out of the lambda into the static fields. */
    @SuppressWarnings("NullAway.Init") // the body sets every field before the static initialiser reads them
    private static final class Handles {
        MenuSlots specimen;
        MenuSlots upgrades;
        FilterValue filter;
        EnumValue<VatStatus> status;
        EnumValue<VatClassLine> dangerClass;
        IntValue culturing;
        IntValue chance;
        IntValue cycle;
        IntValue nutrient;
        IntValue mu;
    }
}
