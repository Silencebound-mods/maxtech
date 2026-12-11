package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.lib.shim.transfer.item.ResourceHandlerSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.booster.BoosterNote;
import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.farms.booster.CatalystItem;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.RateLock;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatCardNote;
import dev.silencebound.maxtech.farms.vat.VatMenu;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.EnumValue;
import dev.silencebound.maxtech.lib.api.menu.FilterValue;
import dev.silencebound.maxtech.lib.api.menu.IntValue;
import dev.silencebound.maxtech.lib.api.menu.LabelValue;
import dev.silencebound.maxtech.farms.machine.MachineTabs;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuItems;
import dev.silencebound.maxtech.lib.api.menu.MenuSlots;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.menu.SlotNotes;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The mineral vat's screen, laid out as the gel vat's ({@link VatMenu}): the culture slot, the four upgrade slots, the
 * drop filter, the status line, how many cards still need research, chance, cycle time and cost per cycle, the rate
 * switch and the player's inventory, with the Hologram, Machine, Label and Guide side tabs ({@link MachineTabs}). Like
 * the gel vat's, two definitions: {@link #SWITCH} with the rate switch and {@link #LOCKED} without it, for packs that
 * lock the rate. The handles are public for tests.
 */
public final class MineralVatMenu {
    public static final String CULTURE_KEY = "gui.maxtech_farms.mineral_vat.culture";
    public static final String TITLE_KEY = "container.maxtech_farms.mineral_vat";
    public static final String CLUSTER_KEY = "gui.maxtech_farms.mineral_vat.cluster";
    public static final String CLUSTER_BONUS_KEY = "gui.maxtech_farms.mineral_vat.cluster_bonus";

    private static final int SLOT_COLUMN = MineralVatBlockEntity.UPGRADES * Layout.SLOT;
    /** Half the slot column, minus the gap: the culture slot and the booster slots side by side. */
    private static final int HALF_COLUMN = (SLOT_COLUMN - Layout.GAP) / 2;
    private static final int FILTER_COLUMNS = 4;
    private static final int INFO_WIDTH = 136;
    /** The culture, upgrade and filter columns together: two slot columns and the gap between them. */
    private static final int LEFT_WIDTH = SLOT_COLUMN + Layout.GAP + FILTER_COLUMNS * Layout.SLOT;
    /** Half the info column, minus the gap: the two cluster lines side by side. */
    private static final int HALF_INFO = (INFO_WIDTH - Layout.GAP) / 2;
    /** How far from the block a player may stand with the screen open, as vanilla's block screens. */
    private static final double REACH = 8.0;

    /** The screen with the rate switch. */
    public static final MineralVatMenu SWITCH = new MineralVatMenu("mineral_vat", true);
    /** The screen without it, while a pack locks the rate. */
    public static final MineralVatMenu LOCKED = new MineralVatMenu("mineral_vat_locked", false);

    public final MenuSlots specimen;
    public final MenuSlots upgrades;
    /** The catalyst and climate card slots. */
    public final MenuSlots boosters;
    /** What the catalyst unlocks: a mineral's output has nothing it opens. */
    public final EnumValue<BoosterNote> boosterNote;
    public final SlotNotes<VatCardNote> cardNotes;
    public final FilterValue filter;
    public final EnumValue<MineralVatStatus> status;
    public final EnumValue<MineralVatMineral> mineral;
    public final EnumValue<MineralVatMedium> medium;
    /** 1 while the vat holds a culture it can grow, else 0: the number lines show only then. */
    public final IntValue culturing;
    public final IntValue chancePercent;
    public final IntValue cycleSeconds;
    public final IntValue nutrient;
    public final IntValue mu;
    public final EnumValue<RateMode> rate;
    public final IntValue lockedCards;
    public final EnumValue<MineralVatTank> tank;
    public final EnumValue<MineralVatNote> note;
    public final @Nullable CycleAction<RateMode> rateSwitch;
    /** Vats in the vat's cluster; 1 alone. */
    public final IntValue clusterSize;
    /** 1 while the vat is in a cluster of two or more, else 0: the cluster lines show only then. */
    public final IntValue inCluster;
    /** The cluster's yield bonus in percent. */
    public final IntValue clusterBonus;
    public final MachineTabs.Hologram hologram;
    public final MachineTabs.Machine machine;
    public final LabelValue label;

    public final MenuDefinition<MineralVatBlockEntity> definition;

    private MineralVatMenu(String name, boolean withSwitch) {
        Handles h = new Handles();
        definition = Menus.define(MaxtechFarms.MOD_ID, name, MineralVatBlockEntity.class, m -> {
            MenuItems<MineralVatBlockEntity> items = m.items(MineralVatBlockEntity::slots, MineralVatBlockEntity.SHAPE);
            // The cluster's shared slots, the holder's own (FM7 item 6); the screen closes when the holder changes.
            MenuItems<MineralVatBlockEntity> shared = m.items(MineralVatBlockEntity::sharedSlots,
                    MineralVatBlockEntity.SHAPE);
            h.specimen = m.slots(items, MineralVatBlockEntity.SPECIMEN, MineralVatBlockEntity.SPECIMEN + 1);
            h.upgrades = m.slots(shared, MineralVatBlockEntity.UPGRADE_FIRST, MineralVatBlockEntity.CATALYST);
            h.boosters = m.slots(shared, MineralVatBlockEntity.CATALYST, MineralVatBlockEntity.SIZE);
            h.boosterNote = m.enumValue(BoosterNote.class,
                    vat -> BoosterNote.of(CatalystItem.tierOf(vat.catalyst()), false));
            h.clusterSize = m.intValue(vat -> vat.cluster().size());
            h.inCluster = m.intValue(vat -> vat.cluster().size() > 1 ? 1 : 0);
            h.clusterBonus = m.intValue(MineralVatBlockEntity::clusterBonusPercent);
            h.cardNotes = m.slotNotes(h.upgrades, VatCardNote.class,
                    (vat, slot) -> VatCardNote.of(vat.lockedCards(), slot - MineralVatBlockEntity.UPGRADE_FIRST));
            h.filter = m.filter(GelVat.FILTER_SLOTS, GelVat.FILTER_TAGS, MineralVatBlockEntity::filter,
                    MineralVatBlockEntity::setFilter);
            h.status = m.enumValue(MineralVatStatus.class, MineralVatStatus::of);
            h.mineral = m.enumValue(MineralVatMineral.class, MineralVatMineral::of);
            h.medium = m.enumValue(MineralVatMedium.class, MineralVatMedium::of);
            h.culturing = m.intValue(vat -> !vat.hasCulture() ? 0 : 1);
            h.chance = m.intValue(MineralVatMenu::chancePercent);
            h.cycle = m.intValue(MineralVatMenu::cycleSeconds);
            h.nutrient = m.intValue(vat -> (int) Math.min(Integer.MAX_VALUE, nutrient(vat)));
            h.mu = m.intValue(vat -> (int) Math.min(Integer.MAX_VALUE, mu(vat)));
            h.rate = m.enumValue(RateMode.class, MineralVatBlockEntity::rateMode);
            h.lockedCards = m.intValue(vat -> Integer.bitCount(vat.lockedCards()));
            h.tank = m.enumValue(MineralVatTank.class, MineralVatTank::of);
            h.note = m.enumValue(MineralVatNote.class, MineralVatNote::of);
            h.rateSwitch = withSwitch ? m.cycle(h.rate, MineralVatBlockEntity::setRateMode) : null;
            CycleAction<RateMode> action = h.rateSwitch;
            Layout rateNode = action == null
                    ? Layout.spacer(INFO_WIDTH, Layout.BUTTON_HEIGHT)
                    : Layout.cycleButton(action, VatMenu.RATE_KEY, INFO_WIDTH);
            h.hologram = MachineTabs.hologramTab(m, MineralVatBlockEntity::display, MineralVatBlockEntity::setDisplay);
            h.machine = MachineTabs.machineTab(m, MineralVatBlockEntity::redstone, MineralVatBlockEntity::display,
                    MineralVatBlockEntity::setDisplay);
            h.label = m.labelTab(MachineTabs.LABEL_ORDER, MineralVatBlockEntity::label,
                    MineralVatBlockEntity::setLabel);
            m.guideTab(MachineTabs.GUIDE_ORDER, MachineTabs.GUIDE, MachineTabs.guidePage("mineral_vat"));
            m.shiftClick(h.specimen, h.upgrades, h.boosters);
            m.validWhile(MineralVatMenu::stillValid);
            m.theme(HubMenu.THEME);
            m.title(TITLE_KEY);
            m.layout(
                    Layout.column(
                            Layout.row(
                                    Layout.column(Layout.SMALL_GAP, Layout.row(
                                            Layout.column(Layout.SMALL_GAP,
                                                    Layout.row(
                                                            Layout.column(Layout.SMALL_GAP, Layout.label(CULTURE_KEY,
                                                                    HALF_COLUMN), Layout.slots(h.specimen, 1, 1)),
                                                            Layout.column(Layout.SMALL_GAP,
                                                                    Layout.label(BoosterNote.SLOTS_KEY, HALF_COLUMN),
                                                                    Layout.slots(h.boosters, Boosters.COUNT, 1))),
                                                    Layout.label(VatMenu.UPGRADES_KEY, SLOT_COLUMN),
                                                    Layout.slots(h.upgrades, MineralVatBlockEntity.UPGRADES, 1)),
                                            Layout.column(Layout.SMALL_GAP,
                                                    Layout.label(VatMenu.FILTER_KEY, FILTER_COLUMNS * Layout.SLOT),
                                                    Layout.filter(h.filter, FILTER_COLUMNS))),
                                            Layout.status(h.mineral, LEFT_WIDTH), Layout.status(h.medium, LEFT_WIDTH),
                                            Layout.status(h.tank, LEFT_WIDTH)),
                                    Layout.column(Layout.SMALL_GAP, Layout.status(h.status, INFO_WIDTH),
                                            Layout.status(h.note, INFO_WIDTH),
                                            Layout.value(h.lockedCards, VatMenu.LOCKED_CARDS_KEY, INFO_WIDTH,
                                                    h.lockedCards),
                                            Layout.value(h.chance, VatMenu.CHANCE_KEY, INFO_WIDTH, h.culturing),
                                            Layout.value(h.cycle, VatMenu.CYCLE_KEY, INFO_WIDTH, h.culturing),
                                            Layout.value(h.nutrient, VatMenu.NUTRIENT_KEY, INFO_WIDTH, h.culturing),
                                            Layout.value(h.mu, VatMenu.MU_KEY, INFO_WIDTH, h.culturing), rateNode,
                                            // No gap above the cluster line: the info column is as tall as the left one
                                            // then.
                                            Layout.column(0, Layout.status(h.boosterNote, INFO_WIDTH), Layout.row(
                                                    Layout.value(h.clusterSize, CLUSTER_KEY, HALF_INFO, h.inCluster),
                                                    Layout.value(h.clusterBonus, CLUSTER_BONUS_KEY, HALF_INFO,
                                                            h.inCluster))))),
                            Layout.column(Layout.SMALL_GAP,
                                    Layout.label(VatMenu.INVENTORY_KEY, Layout.PLAYER_INVENTORY_WIDTH),
                                    Layout.playerInventory())));
        });
        specimen = h.specimen;
        upgrades = h.upgrades;
        boosters = h.boosters;
        boosterNote = h.boosterNote;
        cardNotes = h.cardNotes;
        filter = h.filter;
        status = h.status;
        mineral = h.mineral;
        medium = h.medium;
        culturing = h.culturing;
        chancePercent = h.chance;
        cycleSeconds = h.cycle;
        nutrient = h.nutrient;
        mu = h.mu;
        rate = h.rate;
        lockedCards = h.lockedCards;
        tank = h.tank;
        note = h.note;
        rateSwitch = h.rateSwitch;
        clusterSize = h.clusterSize;
        inCluster = h.inCluster;
        clusterBonus = h.clusterBonus;
        hologram = h.hologram;
        machine = h.machine;
        label = h.label;
    }

    /** Registers both definitions' menu types; once, during mod construction. */
    public static void register(Registrar<MenuType<?>> registrar) {
        SWITCH.definition.register(registrar);
        LOCKED.definition.register(registrar);
    }

    /** The screen for the current config: {@link #LOCKED} while a pack locks the rate, else {@link #SWITCH}. */
    public static MineralVatMenu current() {
        return FarmsServerConfig.ratesLockedMode() == RateLock.OFF ? SWITCH : LOCKED;
    }

    /** Opens {@link #current()} over {@code vat} for {@code player}. Server thread. */
    public static void open(ServerPlayer player, MineralVatBlockEntity vat) {
        current().definition.open(player, vat);
    }

    /** The chance a cycle succeeds, in whole percent rounded down, on the class I curve; 0 without a culture. */
    static int chancePercent(MineralVatBlockEntity vat) {
        if (!vat.hasCulture()) {
            return 0;
        }
        int chance = vat.isSeed()
                ? MineralVatBlockEntity.seedChance()
                : CycleNumbers.chance(vat.stability(), DangerClass.I);
        return chance * 100 / SuccessCurve.CERTAIN;
    }

    /** One cycle in seconds, rounded to the nearest, with the server's floor; 0 without a culture. */
    static int cycleSeconds(MineralVatBlockEntity vat) {
        return !vat.hasCulture()
                ? 0
                : (MineralRolls.cycleTicks(vat, vat.showsBoosted(), FarmsServerConfig.limitsMinCycleTicks()) + 10) / 20;
    }

    private static long nutrient(MineralVatBlockEntity vat) {
        return !vat.hasCulture()
                ? 0
                : MineralRolls.nutrient(vat, vat.showsBoosted(), FarmsServerConfig.ratesBoostNutrientPercent(),
                        FarmsServerConfig.traitsStrengthPercentAt10());
    }

    private static long mu(MineralVatBlockEntity vat) {
        return !vat.hasCulture() ? 0 : MineralRolls.mu(vat, FarmsServerConfig.traitsStrengthPercentAt10());
    }

    /** Whether {@code player} may keep the screen open: the block exists and is within reach. */
    static boolean stillValid(MineralVatBlockEntity vat, Player player) {
        Level at = vat.getLevel();
        return vat.isAlive() && at != null && at.dimension().equals(player.level().dimension())
                && player.distanceToSqr(vat.getBlockPos().getCenter()) <= REACH * REACH && showsShared(vat, player);
    }

    /**
     * Whether the screen {@code player} has open still shows the cluster's shared slots: a screen bound to another
     * holder's slots would move items in a block that no longer shares them (or was broken and dropped them).
     */
    // The same slots object is the point: two holders' slots may hold equal items.
    @SuppressWarnings("ReferenceEquality")
    private static boolean showsShared(MineralVatBlockEntity vat, Player player) {
        AbstractContainerMenu open = player.containerMenu;
        if (open.slots.size() <= MineralVatBlockEntity.UPGRADE_FIRST
                || !(open.getSlot(MineralVatBlockEntity.UPGRADE_FIRST) instanceof ResourceHandlerSlot bound)) {
            return true;
        }
        return bound.getResourceHandler() == vat.sharedSlots();
    }

    @SuppressWarnings("NullAway.Init") // the body sets every field before the constructor reads them
    private static final class Handles {
        MenuSlots specimen;
        MenuSlots upgrades;
        MenuSlots boosters;
        EnumValue<BoosterNote> boosterNote;
        SlotNotes<VatCardNote> cardNotes;
        FilterValue filter;
        EnumValue<MineralVatStatus> status;
        EnumValue<MineralVatMineral> mineral;
        EnumValue<MineralVatMedium> medium;
        IntValue culturing;
        IntValue chance;
        IntValue cycle;
        IntValue nutrient;
        IntValue mu;
        EnumValue<RateMode> rate;
        IntValue lockedCards;
        EnumValue<MineralVatTank> tank;
        EnumValue<MineralVatNote> note;
        @Nullable
        CycleAction<RateMode> rateSwitch;
        IntValue clusterSize;
        IntValue inCluster;
        IntValue clusterBonus;
        MachineTabs.Hologram hologram;
        MachineTabs.Machine machine;
        LabelValue label;
    }
}
