package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.booster.BoosterNote;
import dev.silencebound.maxtech.farms.booster.ClimateNote;
import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.machine.MachineTabs;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.EnumValue;
import dev.silencebound.maxtech.lib.api.menu.FilterValue;
import dev.silencebound.maxtech.lib.api.menu.IntValue;
import dev.silencebound.maxtech.lib.api.menu.LabelValue;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuItems;
import dev.silencebound.maxtech.lib.api.menu.MenuSlots;
import dev.silencebound.maxtech.lib.api.menu.SlotNotes;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat's screen: the specimen slot, the four upgrade slots, the booster slots with the line saying what the
 * catalyst unlocks, the drop filter (items and tags, allow or deny), the status line, the specimen's danger class, how
 * many upgrade cards still need research, chance, cycle time and cost per cycle, the rate switch and the player's
 * inventory, with the Hologram, Machine, Label and Guide side tabs ({@link MachineTabs}). Shift-clicked stacks go to
 * the specimen slot, then the upgrade slots, then the boosters. A menu's layout cannot depend on config, so there are
 * two definitions: {@link #SWITCH} with the rate switch and {@link #LOCKED} without it, for packs that lock the rate
 * ({@code rates.lockedMode}); {@link #open} picks one. The handles are public for tests.
 */
public final class VatMenu {
    public static final String SPECIMEN_KEY = "gui.maxtech_farms.gel_vat.specimen";
    public static final String UPGRADES_KEY = "gui.maxtech_farms.gel_vat.upgrades";
    public static final String FILTER_KEY = "gui.maxtech_farms.gel_vat.filter";
    public static final String CHANCE_KEY = "gui.maxtech_farms.gel_vat.chance";
    public static final String CYCLE_KEY = "gui.maxtech_farms.gel_vat.cycle";
    public static final String NUTRIENT_KEY = "gui.maxtech_farms.gel_vat.nutrient";
    public static final String MU_KEY = "gui.maxtech_farms.gel_vat.mu";
    public static final String RATE_KEY = "gui.maxtech_farms.gel_vat.rate";
    /** "Needs research: 2 upgrades": the cards in the upgrade slots that count nothing until researched. */
    public static final String LOCKED_CARDS_KEY = "gui.maxtech_farms.gel_vat.locked_cards";
    public static final String INVENTORY_KEY = "gui.maxtech_farms.gel_vat.inventory";
    /** Both definitions' title. */
    public static final String TITLE_KEY = "container.maxtech_farms.gel_vat";

    private static final int SLOT_COLUMN = GelVat.UPGRADES * Layout.SLOT;
    private static final int FILTER_COLUMNS = 4;
    private static final int INFO_WIDTH = 136;
    private static final int LEFT_WIDTH = SLOT_COLUMN + Layout.GAP + FILTER_COLUMNS * Layout.SLOT;

    /** The screen with the rate switch. */
    public static final VatMenu SWITCH = new VatMenu("gel_vat", true);
    /** The screen without it, while a pack locks the rate. */
    public static final VatMenu LOCKED = new VatMenu("gel_vat_locked", false);

    public final MenuSlots specimen;
    public final MenuSlots upgrades;
    /** The catalyst and climate card slots. */
    public final MenuSlots boosters;
    /** What the catalyst unlocks ({@link BoosterNote}). */
    public final EnumValue<BoosterNote> boosterNote;
    /** The biome of the climate card ({@link ClimateNote}). */
    public final EnumValue<ClimateNote> climateNote;
    /** Dims the cards the owner's team has not researched. */
    public final SlotNotes<VatCardNote> cardNotes;
    public final FilterValue filter;
    public final EnumValue<VatStatus> status;
    public final EnumValue<VatClassLine> dangerClass;
    /** 1 while the vat holds a specimen it can roll, else 0: the number lines show only then. */
    public final IntValue culturing;
    public final IntValue chancePercent;
    public final IntValue cycleSeconds;
    public final IntValue nutrient;
    public final IntValue mu;
    public final EnumValue<RateMode> rate;
    /** 1 while the vat's cycles run boosted, else 0: the "Boosting" line shows only then. */
    public final IntValue boosting;
    /**
     * How many upgrade cards in the vat count nothing because the owner's team has not researched them; the line shows
     * only above 0.
     */
    public final IntValue lockedCards;
    /** The rate line: boosting, or which rate the owner's team has not researched. */
    public final EnumValue<VatRateNote> rateNote;
    /** The rate switch; null in {@link #LOCKED}. */
    public final @Nullable CycleAction<RateMode> rateSwitch;
    /** The Hologram tab's rows. */
    public final MachineTabs.Hologram hologram;
    /** The Machine tab's rows: redstone and inside view. */
    public final MachineTabs.Machine machine;
    /** The Label tab's value. */
    public final LabelValue label;
    /** How far from the cage a player may stand with the screen open, as vanilla's block screens. */
    private static final double REACH = 8.0;

    public final MenuDefinition<GelVat> definition;

    private VatMenu(String name, boolean withSwitch) {
        Handles h = new Handles();
        definition = Menus.define(MaxtechFarms.MOD_ID, name, GelVat.class, m -> {
            MenuItems<GelVat> items = m.items(GelVat::slots, GelVat.SHAPE);
            h.specimen = m.slots(items, GelVat.SPECIMEN, GelVat.SPECIMEN + 1);
            h.upgrades = m.slots(items, GelVat.UPGRADE_FIRST, GelVat.CATALYST);
            h.cardNotes = m.slotNotes(h.upgrades, VatCardNote.class, VatCardNote::of);
            h.boosters = m.slots(items, GelVat.CATALYST, GelVat.SIZE);
            h.boosterNote = m.enumValue(BoosterNote.class,
                    vat -> BoosterNote.of(vat.catalystTier(), vat.catalystOpens()));
            h.climateNote = m.enumValue(ClimateNote.class, vat -> ClimateNote.of(vat.climate()));
            h.filter = m.filter(GelVat.FILTER_SLOTS, GelVat.FILTER_TAGS, GelVat::filter, GelVat::setFilter);
            h.status = m.enumValue(VatStatus.class, VatStatus::of);
            h.dangerClass = m.enumValue(VatClassLine.class, vat -> VatClassLine.of(vat.dangerClass()));
            h.culturing = m.intValue(vat -> vat.dangerClass() == null ? 0 : 1);
            h.chance = m.intValue(VatMenu::chancePercent);
            h.cycle = m.intValue(VatMenu::cycleSeconds);
            h.nutrient = m.intValue(vat -> (int) Math.min(Integer.MAX_VALUE, nutrient(vat)));
            h.mu = m.intValue(vat -> (int) Math.min(Integer.MAX_VALUE, mu(vat)));
            h.rate = m.enumValue(RateMode.class, GelVat::rateMode);
            h.boosting = m.intValue(vat -> boosted(vat) ? 1 : 0);
            h.lockedCards = m.intValue(vat -> Integer.bitCount(vat.lockedCards()));
            h.rateNote = m.enumValue(VatRateNote.class, VatRateNote::of);
            h.rateSwitch = withSwitch ? m.cycle(h.rate, GelVat::setRateMode) : null;
            CycleAction<RateMode> action = h.rateSwitch;
            Layout rateNode = action == null
                    ? Layout.spacer(INFO_WIDTH, Layout.BUTTON_HEIGHT)
                    : Layout.cycleButton(action, RATE_KEY, INFO_WIDTH);
            h.hologram = MachineTabs.hologramTab(m, GelVat::display, GelVat::setDisplay);
            h.machine = MachineTabs.machineTab(m, GelVat::redstone, GelVat::display, GelVat::setDisplay);
            h.label = m.labelTab(MachineTabs.LABEL_ORDER, GelVat::label, GelVat::setLabel);
            m.guideTab(MachineTabs.GUIDE_ORDER, MachineTabs.GUIDE, MachineTabs.guidePage("gel_vat"));
            m.shiftClick(h.specimen, h.upgrades, h.boosters);
            m.validWhile(VatMenu::stillValid);
            m.theme(HubMenu.THEME);
            m.title(TITLE_KEY);
            m.layout(Layout.column(
                    Layout.row(Layout.column(Layout.SMALL_GAP,
                            Layout.row(Layout.column(Layout.SMALL_GAP, Layout.label(SPECIMEN_KEY, SLOT_COLUMN),
                                    Layout.slots(h.specimen, 1, 1), Layout.label(UPGRADES_KEY, SLOT_COLUMN),
                                    Layout.slots(h.upgrades, GelVat.UPGRADES, 1),
                                    Layout.label(BoosterNote.SLOTS_KEY, SLOT_COLUMN),
                                    Layout.slots(h.boosters, Boosters.COUNT, 1)),
                                    Layout.column(Layout.SMALL_GAP,
                                            Layout.label(FILTER_KEY, FILTER_COLUMNS * Layout.SLOT),
                                            Layout.filter(h.filter, FILTER_COLUMNS))),
                            Layout.column(0, Layout.status(h.boosterNote, LEFT_WIDTH),
                                    Layout.status(h.climateNote, LEFT_WIDTH))),
                            Layout.column(Layout.SMALL_GAP, Layout.status(h.status, INFO_WIDTH),
                                    Layout.status(h.dangerClass, INFO_WIDTH),
                                    Layout.value(h.lockedCards, LOCKED_CARDS_KEY, INFO_WIDTH, h.lockedCards),
                                    Layout.value(h.chance, CHANCE_KEY, INFO_WIDTH, h.culturing),
                                    Layout.value(h.cycle, CYCLE_KEY, INFO_WIDTH, h.culturing),
                                    Layout.value(h.nutrient, NUTRIENT_KEY, INFO_WIDTH, h.culturing),
                                    Layout.value(h.mu, MU_KEY, INFO_WIDTH, h.culturing), rateNode,
                                    Layout.status(h.rateNote, INFO_WIDTH))),
                    Layout.column(Layout.SMALL_GAP, Layout.label(INVENTORY_KEY, Layout.PLAYER_INVENTORY_WIDTH),
                            Layout.playerInventory())));
        });
        specimen = h.specimen;
        upgrades = h.upgrades;
        boosters = h.boosters;
        boosterNote = h.boosterNote;
        climateNote = h.climateNote;
        cardNotes = h.cardNotes;
        filter = h.filter;
        status = h.status;
        dangerClass = h.dangerClass;
        culturing = h.culturing;
        chancePercent = h.chance;
        cycleSeconds = h.cycle;
        nutrient = h.nutrient;
        mu = h.mu;
        rate = h.rate;
        boosting = h.boosting;
        lockedCards = h.lockedCards;
        rateNote = h.rateNote;
        rateSwitch = h.rateSwitch;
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
    public static VatMenu current() {
        return FarmsServerConfig.ratesLockedMode() == RateLock.OFF ? SWITCH : LOCKED;
    }

    /** Opens {@link #current()} over {@code vat} for {@code player}. Server thread. */
    public static void open(ServerPlayer player, GelVat vat) {
        current().definition.open(player, vat);
    }

    /**
     * Whether the screen shows {@code vat}'s numbers boosted: on Boost always, on Auto while its cycles run boosted.
     */
    public static boolean boosted(GelVat vat) {
        return switch (vat.rateMode()) {
            case NORMAL -> false;
            case BOOST -> true;
            case AUTO -> vat.isBoosting();
        };
    }

    /** The chance a cycle of {@code vat}'s specimen succeeds, in whole percent rounded down; 0 for none. */
    static int chancePercent(GelVat vat) {
        DangerClass danger = vat.dangerClass();
        return danger == null ? 0 : CycleNumbers.chance(vat.stability(), danger) * 100 / SuccessCurve.CERTAIN;
    }

    /** One cycle of {@code vat}'s specimen in seconds, rounded to the nearest; 0 for none. */
    static int cycleSeconds(GelVat vat) {
        DangerClass danger = vat.dangerClass();
        return danger == null
                ? 0
                : (CycleNumbers.cycleTicks(danger, boosted(vat), vat.speedPercent(), vat.growth()) + 10) / 20;
    }

    /** Whether {@code player} may keep the screen open: the vat exists and is within reach, measured to its cage. */
    static boolean stillValid(GelVat vat, Player player) {
        ServerLevel at = vat.level().orElse(null);
        if (!vat.isAlive() || at == null || !at.dimension().equals(player.level().dimension())) {
            return false;
        }
        BlockPos min = vat.minCorner();
        double x = Math.clamp(player.getX(), min.getX(), min.getX() + vat.sizeX());
        double y = Math.clamp(player.getY(), min.getY(), min.getY() + vat.sizeY());
        double z = Math.clamp(player.getZ(), min.getZ(), min.getZ() + vat.sizeZ());
        return player.distanceToSqr(x, y, z) <= REACH * REACH;
    }

    private static long nutrient(GelVat vat) {
        DangerClass danger = vat.dangerClass();
        return danger == null ? 0 : CycleNumbers.nutrientPerCycle(danger, boosted(vat), vat.kills(), vat.strength());
    }

    private static long mu(GelVat vat) {
        DangerClass danger = vat.dangerClass();
        return danger == null ? 0 : CycleNumbers.muPerCycle(danger, vat.kills(), vat.strength());
    }

    /** The handles the definition's body makes, carried out of the lambda into the fields. */
    @SuppressWarnings("NullAway.Init") // the body sets every field before the constructor reads them
    private static final class Handles {
        MenuSlots specimen;
        MenuSlots upgrades;
        MenuSlots boosters;
        EnumValue<BoosterNote> boosterNote;
        EnumValue<ClimateNote> climateNote;
        SlotNotes<VatCardNote> cardNotes;
        FilterValue filter;
        EnumValue<VatStatus> status;
        EnumValue<VatClassLine> dangerClass;
        IntValue culturing;
        IntValue chance;
        IntValue cycle;
        IntValue nutrient;
        IntValue mu;
        EnumValue<RateMode> rate;
        IntValue boosting;
        IntValue lockedCards;
        EnumValue<VatRateNote> rateNote;
        @Nullable
        CycleAction<RateMode> rateSwitch;
        MachineTabs.Hologram hologram;
        MachineTabs.Machine machine;
        LabelValue label;
    }
}
