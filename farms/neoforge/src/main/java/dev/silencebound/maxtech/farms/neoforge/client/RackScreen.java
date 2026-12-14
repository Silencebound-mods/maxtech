package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.booster.BoosterNote;
import dev.silencebound.maxtech.farms.booster.ClimateCardItem;
import dev.silencebound.maxtech.farms.booster.ClimateNote;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.lib.api.menu.OnOff;
import dev.silencebound.maxtech.farms.machine.MachineTabs;
import dev.silencebound.maxtech.farms.rack.PlotState;
import dev.silencebound.maxtech.farms.rack.RackEdit;
import dev.silencebound.maxtech.farms.rack.RackMenu;
import dev.silencebound.maxtech.farms.rack.RackStatus;
import dev.silencebound.maxtech.farms.rack.RackMap;
import dev.silencebound.maxtech.farms.rack.RackSync;
import dev.silencebound.maxtech.farms.rack.RackView;
import dev.silencebound.maxtech.farms.rack.RackZones;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTabRow;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SettingsFlyout;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs;
import dev.silencebound.maxtech.lib.api.client.gui.tab.TabbedScreen;
import dev.silencebound.maxtech.lib.api.menu.FlyoutSlot;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import dev.silencebound.maxtech.lib.api.net.Payloads;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The rack screens' shared part (FM5 item 3c, generalised for the stall row in FM6 item 3c). Three pages under a tab
 * row: the Overview (B3: counts per plot state, a bar per rack layer, the plots that need a look with Go), the Zones
 * page (C1: the zone list with its specimen, rate and name, and the layer map where plots are painted into zones, or
 * dragged over to select many for the bulk bar of B4) and the Plot page (one plot: its state, zone and own specimen and
 * rate as exceptions); a kind may add pages after them. A side tab holds the rack's rate for plots in no zone. All
 * state is the menu's {@link RackView}; every change goes to the server as a {@link RackEdit}, which checks it again.
 * The kind's screen says what a plot grows, which specimens its slots take and the lang keys' prefix. Client only.
 */
@SuppressWarnings("EnumOrdinal") // rate numbers only travel to a server of the same build
public abstract class RackScreen<M extends RackMenu<?, ?>> extends TabbedScreen<M> {
    private static final int OVERVIEW = 0;
    private static final int ZONES = 1;
    private static final int PLOT = 2;
    /** The first page a kind adds. */
    protected static final int EXTRA = 3;
    private static final int PAD = 6;
    // The zones page.
    private static final int LIST_W = 92;
    private static final int LIST_Y = 18;
    private static final int ROW_H = 10;
    private static final int LIST_ROWS = 4;
    private static final int MAP_X = 104;
    private static final int MAP_Y = 36;
    private static final int MAP_W = 126;
    private static final int MAP_H = 72;
    private static final int BAR_Y = 111;
    private static final int SPECIMEN_Y = 90;
    // The overview.
    private static final int SMALL_ROWS = 5;
    private static final int PROBLEM_Y = 76;
    private static final int PROBLEM_ROWS = 5;
    /** The specimen slot frame of the plot page. */
    private static final int SLOT_Y = 72;
    private static final int GO_W = 22;
    private static final int GO_H = 9;
    private static final int NONE_COLOUR = 0xFF2A3036;
    private static final int SELECTION = 0xFFFFFFFF;
    private static final int PICKED = 0xFFE3C15A;
    private static final int ZONE_COLOURS = RackZones.MAX_ZONES + 1;
    private static final int[] ZONE_COLOUR = zoneColours();
    private static final ResourceLocation CHIP = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "accent/icon_chip");

    private final String key;
    protected final RackView view;
    private final RackMap map = new RackMap();
    private final List<AbstractWidget> zoneWidgets = new ArrayList<>();
    private final List<AbstractWidget> plotWidgets = new ArrayList<>();
    private final List<AbstractWidget> extraWidgets = new ArrayList<>();
    private final BitSet selected = new BitSet();
    private final IntArrayList stroke = new IntArrayList();
    private final IntArrayList scratch = new IntArrayList();
    private @Nullable AccentTabRow tabRow;
    private @Nullable ZoneNameBox nameBox;
    protected int page = OVERVIEW;
    private int layer;
    /** The zone painted with and shown in the zone settings; {@link RackZones#NONE} paints plots out of their zone. */
    private int brush = RackZones.NONE;
    private boolean painting = true;
    private int picked = -1;
    private int zoneScroll;
    private int layerScroll;
    private int problemScroll;
    private RateMode bulkRate = RateMode.BOOST;
    private boolean requested;
    private boolean focusApplied;
    private int seenRevision = Integer.MIN_VALUE;
    /** The zone ids before a New click, while its answer is awaited; 0 for none awaited. */
    private int awaitedZones;
    private int awaitTicks;
    private int zoneMask;
    // Drag state on the map: -1 when idle, else the pressed button.
    private int dragButton = -1;
    private int dragFromX;
    private int dragFromY;
    private int dragX;
    private int dragY;
    private int lastX;
    private int lastY;

    /** A screen over {@code menu} whose lang keys start with {@code key}. */
    protected RackScreen(M menu, Inventory inventory, Component title, String key) {
        super(menu, inventory, title, RackMenu.WIDTH, RackMenu.HEIGHT);
        this.key = key;
        this.view = menu.view();
        this.titleLabelY = -100;
        this.inventoryLabelX = RackMenu.INVENTORY_X;
        this.inventoryLabelY = RackMenu.INVENTORY_Y - 11;
        tabs().tab(MachineTabs.MACHINE_ORDER, Icon.sprite(CHIP, 12, 12), Component.translatable(key + "tab.machine"),
                machineFlyout()).changed(() -> menu.rackRate() != RateMode.NORMAL);
    }

    /** How many zones a rack of this kind may have; the config's cap. */
    protected abstract int maxZones();

    /** What plot {@code i} grows, as an item to draw; empty for nothing. */
    protected abstract ItemStack plantIcon(int i);

    /** What plot {@code i} grows, by name. */
    protected Component plantName(int i) {
        ItemStack plant = plantIcon(i);
        return plant.isEmpty() ? text("plot.no_plant") : plant.getHoverName();
    }

    /** Why the rack is not formed, as the screen shows it before the plots arrive. */
    protected Component resultText() {
        return Component.translatable(menu.result().translationKey());
    }

    /** The labels of the pages a kind adds after the Plot page. */
    protected List<String> extraPages() {
        return List.of();
    }

    /** Adds the widgets of the pages a kind adds; they show with the page {@link #EXTRA} and up. */
    protected void initExtra(List<AbstractWidget> widgets) {
    }

    /** The kind's page {@code page} became the shown one (or another page did): show or hide its slots. */
    protected void pageShown(int shown) {
    }

    /** Draws the kind's page {@code shown}, from {@link #EXTRA}. */
    protected void drawExtra(GuiGraphicsExtractor graphics, int shown, int mouseX, int mouseY) {
    }

    /** Draws a tooltip over the kind's page; returns whether it did. */
    protected boolean extraTooltip(GuiGraphicsExtractor graphics, int shown, int mouseX, int mouseY) {
        return false;
    }

    private static int[] zoneColours() {
        int[] colours = new int[ZONE_COLOURS];
        for (int i = 1; i < ZONE_COLOURS; i++) {
            float hue = (i * 0.381966F) % 1.0F;
            colours[i] = 0xFF000000 | Mth.hsvToRgb(hue, i % 2 == 0 ? 0.55F : 0.75F, i % 3 == 0 ? 0.75F : 0.9F);
        }
        return colours;
    }

    /** The colour of zone {@code id}; the empty plot's grey for none. */
    static int colourOf(int id) {
        return id <= 0 || id >= ZONE_COLOURS ? NONE_COLOUR : ZONE_COLOUR[id];
    }

    // ---- the Boosters tab

    /** The Boosters tab's place: after the upgrades, before the guide. */
    protected static final int BOOSTERS_ORDER = 3;

    /**
     * Declares the Boosters tab over the menu's catalyst and climate card slots, with the line saying what the catalyst
     * unlocks: {@code chance} gives the catalyst's chance in percent while it opens drops, -1 while it opens none.
     */
    protected final void boostersTab(IntSupplier chance) {
        M menu = this.menu;
        tabs().upgrades(BOOSTERS_ORDER, Icon.item(new ItemStack(BoosterContent.CATALYST_I.get())),
                Component.translatable(BoosterNote.SLOTS_KEY), menu.boosterSlots(), menu.boostersShown(), () -> {
                    Component climate = climateLine(menu.climate());
                    if (menu.catalystTier() == 0) {
                        return climate;
                    }
                    int percent = chance.getAsInt();
                    Component catalyst = percent > 0
                            ? Component.translatable(BoosterNote.CHANCE_KEY, percent)
                            : Component.translatable(BoosterNote.NOTHING.translationKey());
                    return climate == null ? catalyst : Component.empty().append(catalyst).append(". ").append(climate);
                }, () -> menu.catalystTier() == 0 || chance.getAsInt() > 0 ? Accent.GREEN : Accent.AMBER);
    }

    private static @Nullable Component climateLine(@Nullable TagKey<Biome> tag) {
        return tag == null ? null : Component.translatable(ClimateNote.LINE_KEY, ClimateCardItem.name(tag));
    }

    // ---- the Hologram tab

    /** The panels' settings: shown, when lit, which side the summary stands on; mode and side grey while off. */
    protected final SettingsFlyout hologramFlyout() {
        M menu = this.menu;
        return new SettingsFlyout(SettingsFlyout.ROW_WIDTH)
                .header(Component.translatable(MachineTabs.HOLOGRAM_HEADER_KEY))
                .row(Component.translatable(MachineTabs.SHOW_KEY),
                        () -> Component.translatable(OnOff.of(menu.display().hologram()).translationKey()),
                        () -> sendDisplay(menu.display().withHologram(!menu.display().hologram())),
                        () -> sendDisplay(menu.display().withHologram(!menu.display().hologram())),
                        () -> menu.display().hologram() ? 1 : 0,
                        on -> Component.translatable(MachineTabs.SHOW_KEY + ".hint"))
                .row(Component.translatable(MachineTabs.MODE_KEY),
                        () -> Component.translatable(menu.display().mode().translationKey()),
                        () -> sendDisplay(menu.display().withMode(nextMode(menu.display().mode()))),
                        () -> sendDisplay(menu.display().withMode(nextMode(menu.display().mode()))),
                        () -> menu.display().mode().ordinal(),
                        mode -> Component.translatable(HologramMode.values()[mode].translationKey() + ".hint"),
                        () -> menu.display().hologram(), () -> true)
                .row(Component.translatable(MachineTabs.SIDE_KEY),
                        () -> Component.translatable(menu.display().side().translationKey()),
                        () -> sendDisplay(menu.display().withSide(stepSide(menu.display().side(), 1))),
                        () -> sendDisplay(menu.display().withSide(stepSide(menu.display().side(), -1))),
                        () -> menu.display().side().ordinal(),
                        side -> Component.translatable(MachineTabs.SIDE_KEY + ".hint"), () -> menu.display().hologram(),
                        () -> true);
    }

    private static HologramMode nextMode(HologramMode mode) {
        return mode == HologramMode.ALWAYS ? HologramMode.LOOKED_AT : HologramMode.ALWAYS;
    }

    private static PanelSide stepSide(PanelSide side, int direction) {
        PanelSide[] all = PanelSide.values();
        return all[Math.floorMod(side.ordinal() + direction, all.length)];
    }

    private void sendDisplay(MachineDisplay display) {
        send(RackEdit.Op.DISPLAY, RackZones.NONE, RackMenu.packDisplay(display), "", new int[0]);
    }
    // ---- the Machine tab

    /** The rack's rate for plots in no zone; the row that item 3d's Hologram tab sits above. */
    private SettingsFlyout machineFlyout() {
        M menu = this.menu;
        return new SettingsFlyout(SettingsFlyout.ROW_WIDTH).header(Component.translatable(key + "machine.header")).row(
                Component.translatable(key + "machine.rate"),
                () -> Component.translatable(menu.rackRate().translationKey()),
                () -> sendRackRate(step(menu.rackRate(), 1)), () -> sendRackRate(step(menu.rackRate(), -1)),
                () -> menu.rackRate().ordinal(), ordinal -> rateTip(RateMode.values()[ordinal]),
                () -> menu.lockedRate() == null, () -> true);
    }

    private Component rateTip(RateMode mode) {
        Component line = Component.translatable(key + "machine.rate.hint");
        RateMode locked = menu.lockedRate();
        if (locked != null) {
            return line.copy().append("\n").append(
                    Component.translatable(key + "rate_locked", Component.translatable(locked.translationKey())));
        }
        return line.copy().append("\n").append(Component.translatable(mode.translationKey() + ".hint"));
    }

    /** The next rate the player may choose after {@code from}, {@code direction} steps round; {@code from} if none. */
    private RateMode step(RateMode from, int direction) {
        RateMode[] all = RateMode.values();
        for (int i = 1; i <= all.length; i++) {
            RateMode next = all[Math.floorMod(from.ordinal() + direction * i, all.length)];
            if (menu.mayChoose(next)) {
                return next;
            }
        }
        return from;
    }

    private void sendRackRate(RateMode mode) {
        if (mode != menu.rackRate()) {
            send(RackEdit.Op.RACK_RATE, RackZones.NONE, mode.ordinal(), "", new int[0]);
        }
    }

    // ---- layout

    @Override
    protected void placePanel() {
        topPos = Accent.top(height, imageHeight);
        int widest = Math.max(SettingsFlyout.ROW_WIDTH, SideTabLayout.UPGRADES_MIN_WIDTH);
        int extra = SideTabs.GAP + SideTabs.TAB + SideTabs.GAP + SideTabs.outerWidth(widest);
        leftPos = Math.max(0, (width - imageWidth - extra) / 2);
    }

    @Override
    protected void init() {
        super.init();
        List<AccentTabRow.Tab> labels = new ArrayList<>(List.of(AccentTabRow.Tab.text(text("tab.overview").getString()),
                AccentTabRow.Tab.text(text("tab.zones").getString()),
                AccentTabRow.Tab.text(text("tab.plot").getString())));
        for (String extra : extraPages()) {
            labels.add(AccentTabRow.Tab.text(text(extra).getString()));
        }
        int rowWidth = new AccentTabRow(font, 0, 0, labels).width();
        AccentTabRow row = new AccentTabRow(font, leftPos + imageWidth - PAD - rowWidth,
                topPos - AccentButton.COMPACT_HEIGHT + 1, labels).theme(HubMenu.THEME);
        row.setActive(page);
        tabRow = row;
        zoneWidgets.clear();
        plotWidgets.clear();
        extraWidgets.clear();
        initZones();
        initPlot();
        initExtra(extraWidgets);
        showPage(page);
        if (!requested) {
            requested = true;
            // The server sends the plots only when asked, so the first sync cannot arrive before this screen exists.
            pressButton(RackMenu.REQUEST);
        }
    }

    private void initZones() {
        int h = AccentButton.COMPACT_HEIGHT;
        int x = leftPos + PAD;
        int y = topPos + LIST_Y + LIST_ROWS * ROW_H + 2;
        zoneWidgets.add(compact(x, y, 44, text("zone.new"), () -> view.zones().size() < maxZones(), this::newZone)
                .tooltip(text("zone.new.hint")));
        zoneWidgets.add(compact(x + 46, y, LIST_W - 46, text("zone.delete"), () -> brush != RackZones.NONE,
                () -> send(RackEdit.Op.REMOVE_ZONE, brush, -1, "", new int[0])));
        ZoneNameBox box = new ZoneNameBox(x, y + h + 3, LIST_W, h);
        nameBox = box;
        zoneWidgets.add(addRenderableWidget(box));
        zoneWidgets.add(compact(x + 22, topPos + SPECIMEN_Y + 3, LIST_W - 22, text("zone.rate", ""),
                () -> brush != RackZones.NONE, () -> sendZoneRate(1))
                .label(() -> text("zone.rate", rateName(zoneRate()))).onRightClick(() -> sendZoneRate(-1)));
        int rx = leftPos + MAP_X;
        zoneWidgets.add(compact(rx, topPos + 7, 14, Component.literal("<"), () -> layer > 0, () -> layer--));
        zoneWidgets.add(compact(rx + MAP_W - 14, topPos + 7, 14, Component.literal(">"),
                () -> layer < view.layers() - 1, () -> layer++));
        zoneWidgets.add(compact(rx, topPos + 21, 40, text("mode.paint"), () -> true, () -> painting = true)
                .lit(() -> painting).tooltip(text("mode.paint.hint")));
        zoneWidgets.add(compact(rx + 42, topPos + 21, 40, text("mode.select"), () -> true, () -> painting = false)
                .lit(() -> !painting).tooltip(text("mode.select.hint")));
        zoneWidgets.add(compact(rx + 84, topPos + 21, MAP_W - 84, text("select.layer"), () -> view.size() > 0, () -> {
            for (int i = 0; i < view.size(); i++) {
                if (view.layer(i) == layer) {
                    selected.set(i);
                }
            }
        }).tooltip(text("select.layer.hint")));
        int by = topPos + BAR_Y;
        zoneWidgets.add(compact(leftPos + 62, by, 42, text("bulk.zone"), this::hasSelection,
                () -> send(RackEdit.Op.ASSIGN, brush, -1, "", selectedPlots())).tooltip(text("bulk.zone.hint")));
        zoneWidgets.add(
                compact(leftPos + 106, by, 42, text("bulk.rate", ""), () -> true, () -> bulkRate = step(bulkRate, 1))
                        .label(() -> rateName(bulkRate)).onRightClick(() -> bulkRate = step(bulkRate, -1))
                        .tooltip(text("bulk.rate.hint")));
        zoneWidgets.add(compact(leftPos + 150, by, 34, text("bulk.set"), this::hasSelection,
                () -> send(RackEdit.Op.PLOT_RATE, RackZones.NONE, bulkRate.ordinal(), "", selectedPlots()))
                .tooltip(text("bulk.set.hint")));
        zoneWidgets.add(compact(leftPos + 186, by, 28, text("bulk.clear"), this::hasSelection,
                () -> send(RackEdit.Op.CLEAR, RackZones.NONE, -1, "", selectedPlots()))
                .tooltip(text("bulk.clear.hint")));
        zoneWidgets.add(compact(leftPos + 216, by, 14, Component.literal("x"), this::hasSelection, selected::clear)
                .tooltip(text("bulk.deselect")));
    }

    private void initPlot() {
        int x = leftPos + PAD;
        plotWidgets.add(compact(x, topPos + 94, 110, text("plot.rate", ""), () -> picked >= 0, () -> sendPlotRate(1))
                .label(() -> text("plot.rate", ownRateName())).onRightClick(() -> sendPlotRate(-1))
                .tooltip(text("plot.rate.hint")));
        plotWidgets.add(compact(x, topPos + 108, 110, text("plot.clear"), () -> picked >= 0 && exception(picked),
                () -> send(RackEdit.Op.CLEAR, RackZones.NONE, -1, "", new int[]{picked}))
                .tooltip(text("plot.clear.hint")));
        plotWidgets.add(compact(x + 114, topPos + 108, 110, text("plot.map"), () -> picked >= 0, () -> {
            layer = view.layer(picked);
            showPage(ZONES);
        }));
    }

    private AccentButton compact(int x, int y, int width, Component label, BooleanSupplier enabled, Runnable action) {
        AccentButton button = new AccentButton(x, y, width, AccentButton.COMPACT_HEIGHT, label, enabled, action)
                .theme(HubMenu.THEME);
        return addRenderableWidget(button);
    }

    protected Component text(String suffix, Object... args) {
        return Component.translatable(key + suffix, args);
    }

    private void showPage(int next) {
        page = next;
        AccentTabRow row = tabRow;
        if (row != null) {
            row.setActive(next);
        }
        for (AbstractWidget widget : zoneWidgets) {
            widget.visible = next == ZONES;
        }
        for (AbstractWidget widget : plotWidgets) {
            widget.visible = next == PLOT;
        }
        for (AbstractWidget widget : extraWidgets) {
            widget.visible = next >= EXTRA;
        }
        pageShown(next);
        if (next == ZONES) {
            layer = Mth.clamp(layer, 0, Math.max(0, view.layers() - 1));
        }
    }

    private void pressButton(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    protected void send(RackEdit.Op op, int zone, int value, String text, int[] plots) {
        Payloads.sendToServer(new RackEdit(menu.containerId, view.shapeRevision(), op, zone, value, text, plots));
    }

    // ---- state

    @Override
    protected void containerTick() {
        super.containerTick();
        map.update(view);
        if (view.shapeRevision() != seenRevision) {
            // Plot indices belong to one shape; the old selection means nothing in the new one.
            seenRevision = view.shapeRevision();
            selected.clear();
            stroke.clear();
            dragButton = -1;
            if (picked >= view.size()) {
                picked = -1;
            }
            layer = Mth.clamp(layer, 0, Math.max(0, view.layers() - 1));
        }
        if (!focusApplied && view.shapeRevision() >= 0) {
            focusApplied = true;
            int focus = view.focus();
            if (focus >= 0 && focus < view.size()) {
                pick(focus);
                showPage(PLOT);
            }
        }
        int mask = 0;
        for (RackSync.ZoneLine zone : view.zones()) {
            mask |= 1 << zone.id();
        }
        if (awaitedZones != 0 && mask != awaitedZones) {
            int added = mask & ~awaitedZones;
            if (added != 0) {
                brush = Integer.numberOfTrailingZeros(added);
            }
            awaitedZones = 0;
        }
        zoneMask = mask;
        if (awaitedZones != 0 && --awaitTicks <= 0) {
            awaitedZones = 0;
        }
        zoneScroll = Mth.clamp(zoneScroll, 0, Math.max(0, view.zones().size() + 1 - LIST_ROWS));
        if (brush != RackZones.NONE && view.zone(brush) == null) {
            brush = RackZones.NONE;
        }
        ZoneNameBox box = nameBox;
        if (box != null) {
            box.follow();
        }
    }

    private void pick(int index) {
        picked = index;
        layer = view.layer(index);
    }

    private boolean hasSelection() {
        return !selected.isEmpty();
    }

    private int[] selectedPlots() {
        return selected.stream().toArray();
    }

    private boolean exception(int index) {
        return PlotState.isException(view.state(index));
    }

    private RateMode zoneRate() {
        RackSync.ZoneLine zone = view.zone(brush);
        return zone == null ? RateMode.NORMAL : zone.rate();
    }

    private static Component rateName(RateMode mode) {
        return Component.translatable(mode.translationKey());
    }

    private void sendZoneRate(int direction) {
        if (brush != RackZones.NONE) {
            RateMode next = step(zoneRate(), direction);
            if (next != zoneRate()) {
                send(RackEdit.Op.ZONE_RATE, brush, next.ordinal(), "", new int[0]);
            }
        }
    }

    private Component ownRateName() {
        RateMode own = picked >= 0 && picked < view.size() ? PlotState.ownRate(view.state(picked)) : null;
        return own == null ? text("plot.rate.off") : rateName(own);
    }

    /** Steps the picked plot's own rate round: off, then each rate the player may choose. */
    private void sendPlotRate(int direction) {
        if (picked < 0 || picked >= view.size()) {
            return;
        }
        RateMode own = PlotState.ownRate(view.state(picked));
        RateMode[] all = RateMode.values();
        int next = own == null ? -1 : own.ordinal();
        for (int i = 0; i <= all.length; i++) {
            next = Math.floorMod(next + 1 + direction, all.length + 1) - 1;
            if (next == -1 || menu.mayChoose(all[next])) {
                break;
            }
        }
        send(RackEdit.Op.PLOT_RATE, RackZones.NONE, next, "", new int[]{picked});
    }

    /** What the picked plot holds as its own specimen: the sync tells only that there is one, so a marker stack. */
    private ItemStack ownSpecimen() {
        return picked >= 0 && picked < view.size() && PlotState.ownSpecimen(view.state(picked))
                ? plantIcon(picked)
                : ItemStack.EMPTY;
    }

    private void newZone() {
        awaitedZones = zoneMask == 0 ? 1 : zoneMask;
        awaitTicks = 40;
        send(RackEdit.Op.CREATE_ZONE, RackZones.NONE, -1, "", selectedPlots());
    }

    // ---- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x();
        double y = event.y();
        AccentTabRow row = tabRow;
        if (event.button() == 0 && row != null) {
            int at = row.tabAt(x, y);
            if (at >= 0) {
                showPage(at);
                return true;
            }
        }
        if (page == OVERVIEW && event.button() == 0 && clickOverview(x - leftPos, y - topPos)) {
            return true;
        }
        if (page == ZONES && clickZones(event, x - leftPos, y - topPos)) {
            return true;
        }
        if (page == PLOT && event.button() == 0 && inside(x - leftPos, y - topPos, PAD, SLOT_Y, 18, 18)) {
            specimenClick(RackEdit.Op.PLOT_SPECIMEN, RackZones.NONE, picked >= 0 ? new int[]{picked} : null);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void specimenClick(RackEdit.Op op, int zone, int @Nullable [] plots) {
        if (plots != null || op == RackEdit.Op.ZONE_SPECIMEN) {
            send(op, zone, -1, "", plots == null ? new int[0] : plots);
        }
    }

    private static boolean inside(double px, double py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    private boolean clickOverview(double x, double y) {
        IntArrayList problems = problems();
        for (int row = 0; row < PROBLEM_ROWS; row++) {
            int at = problemScroll + row;
            if (at >= problems.size()) {
                break;
            }
            if (inside(x, y, RackMenu.WIDTH - PAD - GO_W, PROBLEM_Y + 11 + row * ROW_H, GO_W, GO_H)) {
                pick(problems.getInt(at));
                selected.clear();
                selected.set(picked);
                showPage(PLOT);
                return true;
            }
        }
        return false;
    }

    private boolean clickZones(MouseButtonEvent event, double x, double y) {
        if (inside(x, y, PAD, LIST_Y, LIST_W, LIST_ROWS * ROW_H) && event.button() == 0) {
            int entry = zoneScroll + (int) ((y - LIST_Y) / ROW_H);
            List<RackSync.ZoneLine> zones = view.zones();
            if (entry == 0) {
                brush = RackZones.NONE;
            } else if (entry - 1 < zones.size()) {
                brush = zones.get(entry - 1).id();
            }
            return true;
        }
        if (event.button() == 0 && brush != RackZones.NONE && inside(x, y, PAD, SPECIMEN_Y, 18, 18)) {
            specimenClick(RackEdit.Op.ZONE_SPECIMEN, brush, null);
            return true;
        }
        if (inside(x, y, MAP_X, MAP_Y, MAP_W, MAP_H) && (event.button() == 0 || event.button() == 1)
                && view.size() > 0) {
            dragButton = event.button();
            dragFromX = (int) x - MAP_X;
            dragFromY = (int) y - MAP_Y;
            dragX = dragFromX;
            dragY = dragFromY;
            lastX = dragFromX;
            lastY = dragFromY;
            stroke.clear();
            if (paintsNow()) {
                touch(dragFromX, dragFromY);
            }
            return true;
        }
        return false;
    }

    /** Whether the drag in progress paints (left button in Paint mode, or any right button), rather than selects. */
    private boolean paintsNow() {
        return dragButton == 1 || (dragButton == 0 && painting);
    }

    private int cell() {
        return map.cellSize(MAP_W, MAP_H);
    }

    /** Adds the plot under map pixel ({@code px}, {@code py}) to the stroke. */
    private void touch(int px, int py) {
        int index = map.plotAt(layer, px, py, cell());
        if (index >= 0 && !stroke.contains(index)) {
            stroke.add(index);
            picked = index;
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragButton >= 0 && event.button() == dragButton) {
            int px = Mth.clamp((int) (event.x() - leftPos) - MAP_X, 0, MAP_W - 1);
            int py = Mth.clamp((int) (event.y() - topPos) - MAP_Y, 0, MAP_H - 1);
            if (paintsNow()) {
                int steps = Math.max(Math.abs(px - lastX), Math.abs(py - lastY)) / Math.max(1, cell() / 2);
                for (int i = 1; i <= steps; i++) {
                    touch(lastX + (px - lastX) * i / steps, lastY + (py - lastY) * i / steps);
                }
                touch(px, py);
            }
            lastX = px;
            lastY = py;
            dragX = px;
            dragY = py;
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragButton >= 0 && event.button() == dragButton) {
            if (paintsNow()) {
                if (!stroke.isEmpty()) {
                    send(RackEdit.Op.ASSIGN, dragButton == 1 ? RackZones.NONE : brush, -1, "", stroke.toIntArray());
                }
            } else {
                finishSelect(event.hasShiftDown());
            }
            stroke.clear();
            dragButton = -1;
            return true;
        }
        return super.mouseReleased(event);
    }

    private void finishSelect(boolean add) {
        scratch.clear();
        map.collect(layer, dragFromX, dragFromY, dragX, dragY, cell(), scratch);
        if (!add) {
            selected.clear();
        }
        for (int i = 0; i < scratch.size(); i++) {
            int index = scratch.getInt(i);
            if (add && scratch.size() == 1 && selected.get(index)) {
                selected.clear(index);
            } else {
                selected.set(index);
            }
        }
        if (scratch.size() == 1) {
            picked = scratch.getInt(0);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int step = scrollY > 0 ? -1 : 1;
        double x = mouseX - leftPos;
        double y = mouseY - topPos;
        if (page == ZONES && inside(x, y, PAD, LIST_Y, LIST_W, LIST_ROWS * ROW_H)) {
            zoneScroll = Mth.clamp(zoneScroll + step, 0, Math.max(0, view.zones().size() + 1 - LIST_ROWS));
            return true;
        }
        if (page == ZONES && inside(x, y, MAP_X, MAP_Y, MAP_W, MAP_H)) {
            layer = Mth.clamp(layer - step, 0, Math.max(0, view.layers() - 1));
            return true;
        }
        if (page == OVERVIEW) {
            if (x >= 116 && y < PROBLEM_Y) {
                layerScroll = Mth.clamp(layerScroll + step, 0, Math.max(0, view.layers() - SMALL_ROWS));
            } else if (y >= PROBLEM_Y) {
                problemScroll = Mth.clamp(problemScroll + step, 0, Math.max(0, problems().size() - PROBLEM_ROWS));
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        ZoneNameBox box = nameBox;
        if (box != null && box.isFocused() && !event.isEscape()) {
            return box.keyPressed(event.key(), event.scancode(), event.modifiers()) || box.canConsumeInput();
        }
        return super.keyPressed(event);
    }

    // ---- drawing

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        Accent.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY, HubMenu.THEME);
        for (Slot slot : menu.slots) {
            if (!(slot instanceof FlyoutSlot) && slot.isActive()) {
                Accent.slot(graphics, leftPos + slot.x, topPos + slot.y);
            }
        }
        AccentTabRow row = tabRow;
        if (row != null) {
            row.draw(graphics, font, mouseX, mouseY);
        }
        TextScale.text(graphics, font, playerInventoryTitle, leftPos + inventoryLabelX, topPos + inventoryLabelY,
                Accent.palette().label(), false);
        if (page >= EXTRA) {
            drawExtra(graphics, page, mouseX, mouseY);
            return;
        }
        if (view.size() == 0) {
            TextScale.text(graphics, font, resultText(), leftPos + PAD, topPos + 10, Accent.palette().label(), false);
            return;
        }
        switch (page) {
            case OVERVIEW -> drawOverview(graphics, mouseX, mouseY);
            case ZONES -> drawZones(graphics);
            default -> drawPlot(graphics);
        }
    }

    protected void label(GuiGraphicsExtractor graphics, Component text, int x, int y, int colour) {
        TextScale.text(graphics, font, text, leftPos + x, topPos + y, colour, false);
    }

    protected void heading(GuiGraphicsExtractor graphics, Component text, int x, int y) {
        label(graphics, text, x, y, Accent.theme(HubMenu.THEME).heading());
    }

    private String fit(Component text, int room) {
        return font.plainSubstrByWidth(text.getString(), room);
    }

    private void drawOverview(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int line = TextScale.lineHeight(font);
        heading(graphics, text("overview.plots", view.size()), PAD, 7);
        int y = 18;
        int shown = 0;
        for (RackStatus status : view.statuses()) {
            int count = view.count(status);
            if (count == 0 || shown >= SMALL_ROWS) {
                continue;
            }
            shown++;
            AccentStatus tone = AccentStatus.valueOf(status.tone().name());
            AccentStatus.dot(graphics, leftPos + PAD, topPos + AccentStatus.dotY(y, line), tone.colour());
            label(graphics, Component.literal(fit(Component.translatable(status.translationKey()), 80)),
                    PAD + AccentStatus.SIZE + 3, y, Accent.theme(HubMenu.THEME).text());
            String number = Integer.toString(count);
            label(graphics, Component.literal(number), 112 - font.width(number), y, Accent.theme(HubMenu.THEME).text());
            y += ROW_H;
        }
        heading(graphics, text("overview.layers"), 118, 7);
        for (int row = 0; row < SMALL_ROWS; row++) {
            int at = layerScroll + row;
            if (at >= view.layers()) {
                break;
            }
            int ry = 18 + row * ROW_H;
            label(graphics, text("layer.short", at + 1), 118, ry, Accent.palette().label());
            int total = view.plotsOn(at);
            int running = view.runningOn(at);
            Accent.horizontalBar(graphics, leftPos + 136, topPos + ry + 2, 60, 5,
                    total == 0 ? 0 : running / (float) total, HubMenu.THEME);
            label(graphics, Component.literal(running + "/" + total), 200, ry, Accent.theme(HubMenu.THEME).text());
        }
        IntArrayList problems = problems();
        heading(graphics, text("overview.problems", problems.size()), PAD, PROBLEM_Y - 1);
        if (problems.isEmpty()) {
            label(graphics, text("overview.fine"), PAD, PROBLEM_Y + 11, Accent.palette().label());
            return;
        }
        for (int row = 0; row < PROBLEM_ROWS; row++) {
            int at = problemScroll + row;
            if (at >= problems.size()) {
                break;
            }
            int i = problems.getInt(at);
            int ry = PROBLEM_Y + 11 + row * ROW_H;
            RackStatus status = view.status(i);
            AccentStatus.dot(graphics, leftPos + PAD, topPos + AccentStatus.dotY(ry, line),
                    AccentStatus.valueOf(status.tone().name()).colour());
            label(graphics, Component.literal(fit(text("plot.where", view.layer(i) + 1, view.x(i), view.z(i)), 56)),
                    PAD + AccentStatus.SIZE + 3, ry, Accent.theme(HubMenu.THEME).text());
            label(graphics, Component.literal(fit(Component.translatable(status.translationKey()), 110)), 78, ry,
                    Accent.palette().label());
            int gx = RackMenu.WIDTH - PAD - GO_W;
            boolean hovered = inside(mouseX - leftPos, mouseY - topPos, gx, ry, GO_W, GO_H);
            Accent.button(graphics, font, leftPos + gx, topPos + ry, GO_W, GO_H, text("go"), hovered, HubMenu.THEME);
        }
    }

    /** The plots that need a look, in the rack's order; rebuilt on a version change. */
    private final IntArrayList problemList = new IntArrayList();
    private int problemVersion = -1;

    private IntArrayList problems() {
        if (problemVersion != view.version()) {
            problemVersion = view.version();
            problemList.clear();
            for (int i = 0; i < view.size(); i++) {
                if (view.needsAttention(i)) {
                    problemList.add(i);
                }
            }
            problemScroll = Mth.clamp(problemScroll, 0, Math.max(0, problemList.size() - PROBLEM_ROWS));
        }
        return problemList;
    }

    private void drawZones(GuiGraphicsExtractor graphics) {
        int palette = Accent.theme(HubMenu.THEME).text();
        heading(graphics, text("zone.header", view.zones().size(), maxZones()), PAD, 7);
        List<RackSync.ZoneLine> zones = view.zones();
        for (int row = 0; row < LIST_ROWS; row++) {
            int entry = zoneScroll + row;
            if (entry > zones.size()) {
                break;
            }
            int id = entry == 0 ? RackZones.NONE : zones.get(entry - 1).id();
            int ry = LIST_Y + row * ROW_H;
            if (id == brush) {
                graphics.fill(leftPos + PAD, topPos + ry, leftPos + PAD + LIST_W, topPos + ry + ROW_H - 1,
                        Accent.theme(HubMenu.THEME).accentDim());
            }
            graphics.fill(leftPos + PAD + 1, topPos + ry + 1, leftPos + PAD + 6, topPos + ry + 6, colourOf(id));
            Component name = entry == 0 ? text("zone.none") : Component.literal(zones.get(entry - 1).name());
            String count = Integer.toString(view.plotsIn(id));
            label(graphics, Component.literal(fit(name, LIST_W - 12 - font.width(count) - 4)), PAD + 9, ry, palette);
            label(graphics, Component.literal(count), PAD + LIST_W - 2 - font.width(count), ry,
                    Accent.palette().label());
        }
        if (brush != RackZones.NONE) {
            RackSync.ZoneLine zone = view.zone(brush);
            ItemStack specimen = zone == null ? ItemStack.EMPTY : zone.specimen();
            Accent.slot(graphics, leftPos + PAD + 1, topPos + SPECIMEN_Y + 1);
            graphics.fakeItem(specimen, leftPos + PAD + 1, topPos + SPECIMEN_Y + 1);
        }
        int cell = cell();
        heading(graphics, text("layer", layer + 1, Math.max(1, view.layers())), MAP_X + 18, 9);
        graphics.fill(leftPos + MAP_X - 1, topPos + MAP_Y - 1, leftPos + MAP_X + MAP_W + 1, topPos + MAP_Y + MAP_H + 1,
                Accent.OUTLINE);
        graphics.fill(leftPos + MAP_X, topPos + MAP_Y, leftPos + MAP_X + MAP_W, topPos + MAP_Y + MAP_H, Accent.SLOT);
        int size = cell >= 4 ? cell - 1 : cell;
        for (int i = 0; i < view.size(); i++) {
            if (view.layer(i) != layer) {
                continue;
            }
            int x = leftPos + MAP_X + map.column(i) * cell;
            int y = topPos + MAP_Y + map.row(i) * cell;
            int state = view.state(i);
            graphics.fill(x, y, x + size, y + size, colourOf(PlotState.zone(state)));
            if (cell >= 4 && view.needsAttention(i)) {
                graphics.outline(x, y, size, size, AccentStatus.valueOf(view.status(i).tone().name()).colour());
            }
            if (cell >= 5 && PlotState.isException(state)) {
                graphics.fill(x + size - 2, y, x + size, y + 2, SELECTION);
            }
            if (selected.get(i)) {
                graphics.outline(x, y, size, size, SELECTION);
            }
            if (i == picked) {
                graphics.outline(x - 1, y - 1, size + 2, size + 2, PICKED);
            }
        }
        for (int i = 0; i < stroke.size(); i++) {
            int index = stroke.getInt(i);
            int x = leftPos + MAP_X + map.column(index) * cell;
            int y = topPos + MAP_Y + map.row(index) * cell;
            int shade = dragButton == 1 ? NONE_COLOUR : colourOf(brush);
            graphics.fill(x, y, x + size, y + size, shade);
            graphics.outline(x, y, size, size, SELECTION);
        }
        if (dragButton == 0 && !painting) {
            int x0 = leftPos + MAP_X + Math.min(dragFromX, dragX);
            int y0 = topPos + MAP_Y + Math.min(dragFromY, dragY);
            graphics.outline(x0, y0, Math.abs(dragX - dragFromX) + 1, Math.abs(dragY - dragFromY) + 1, SELECTION);
        }
        label(graphics, text("bulk.selected", selected.cardinality()), PAD, BAR_Y + 2, Accent.palette().label());
    }

    private void drawPlot(GuiGraphicsExtractor graphics) {
        int text = Accent.theme(HubMenu.THEME).text();
        if (picked < 0 || picked >= view.size()) {
            label(graphics, text("plot.none"), PAD, 10, Accent.palette().label());
            return;
        }
        int state = view.state(picked);
        int line = TextScale.lineHeight(font);
        heading(graphics, text("plot.where", view.layer(picked) + 1, view.x(picked), view.z(picked)), PAD, 7);
        RackStatus status = view.status(picked);
        AccentStatus.dot(graphics, leftPos + PAD, topPos + AccentStatus.dotY(20, line),
                AccentStatus.valueOf(status.tone().name()).colour());
        label(graphics, Component.translatable(status.translationKey()), PAD + AccentStatus.SIZE + 3, 20, text);
        graphics.fakeItem(plantIcon(picked), leftPos + PAD, topPos + 31);
        label(graphics, plantName(picked), PAD + 20, 35, text);
        int zone = PlotState.zone(state);
        RackSync.ZoneLine zoneLine = view.zone(zone);
        graphics.fill(leftPos + PAD, topPos + 52, leftPos + PAD + 5, topPos + 57, colourOf(zone));
        label(graphics, zoneLine == null ? text("zone.none") : Component.literal(zoneLine.name()), PAD + 9, 50, text);
        label(graphics, text("plot.own_specimen"), PAD, SLOT_Y - line - 1, Accent.palette().label());
        Accent.slot(graphics, leftPos + PAD + 1, topPos + SLOT_Y + 1);
        graphics.fakeItem(ownSpecimen(), leftPos + PAD + 1, topPos + SLOT_Y + 1);
        List<String> hint = PlotHint.lines(text("plot.exception.hint").getString(), imageWidth,
                s -> TextScale.width(font, s));
        int top = SLOT_Y + 9 - hint.size() * line / 2;
        for (int i = 0; i < hint.size(); i++) {
            label(graphics, Component.literal(hint.get(i)), PlotHint.X, top + i * line, Accent.palette().label());
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        if (page >= EXTRA) {
            extraTooltip(graphics, page, mouseX, mouseY);
            return;
        }
        if (!menu.getCarried().isEmpty() || view.size() == 0) {
            return;
        }
        double x = mouseX - leftPos;
        double y = mouseY - topPos;
        List<Component> lines = new ArrayList<>();
        if (page == ZONES && inside(x, y, MAP_X, MAP_Y, MAP_W, MAP_H) && dragButton < 0) {
            int index = map.plotAt(layer, (int) x - MAP_X, (int) y - MAP_Y, cell());
            if (index >= 0) {
                plotTooltip(index, lines);
            }
        } else if (page == ZONES && brush != RackZones.NONE && inside(x, y, PAD, SPECIMEN_Y, 18, 18)) {
            RackSync.ZoneLine zone = view.zone(brush);
            if (zone != null && !zone.specimen().isEmpty()) {
                graphics.graphics().renderTooltip(font, zone.specimen(), mouseX, mouseY);
                return;
            }
            lines.add(text("zone.specimen.hint"));
        } else if (page == PLOT && picked >= 0 && picked < view.size() && inside(x, y, PAD, SLOT_Y, 18, 18)) {
            lines.add(text("plot.specimen.hint"));
        } else if (page == OVERVIEW
                && inside(x, y, PAD, PROBLEM_Y + 11, RackMenu.WIDTH - 2 * PAD, PROBLEM_ROWS * ROW_H)) {
            int at = problemScroll + (int) ((y - PROBLEM_Y - 11) / ROW_H);
            IntArrayList problems = problems();
            if (at >= 0 && at < problems.size()) {
                plotTooltip(problems.getInt(at), lines);
            }
        }
        if (!lines.isEmpty()) {
            graphics.graphics().renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    private void plotTooltip(int index, List<Component> lines) {
        int state = view.state(index);
        lines.add(text("plot.where", view.layer(index) + 1, view.x(index), view.z(index)));
        lines.add(plantName(index));
        lines.add(Component.translatable(view.status(index).translationKey()));
        RackSync.ZoneLine zone = view.zone(PlotState.zone(state));
        lines.add(zone == null ? text("zone.none") : text("plot.zone", zone.name()));
        if (PlotState.isException(state)) {
            lines.add(text("plot.exception"));
        }
    }

    /** The zone name field: edits the name of the zone being painted with, sent on Enter or when it loses focus. */
    private final class ZoneNameBox extends EditBox {
        private int shownFor = -1;
        private boolean syncing;

        ZoneNameBox(int x, int y, int width, int height) {
            super(RackScreen.this.font, x, y, width, height, Component.translatable(key + "zone.name"));
            setMaxLength(RackZones.MAX_NAME);
            setHint(text("zone.name.hint"));
            setResponder(value -> {
            });
        }

        /** Keeps the box showing the zone being painted with unless the player is typing in it. */
        void follow() {
            RackSync.ZoneLine zone = view.zone(brush);
            active = brush != RackZones.NONE;
            if (!isFocused() && (shownFor != brush || (zone != null && !zone.name().equals(getValue())))) {
                syncing = true;
                setValue(zone == null ? "" : zone.name());
                syncing = false;
                shownFor = brush;
            }
        }

        private void commit() {
            RackSync.ZoneLine zone = view.zone(brush);
            String value = getValue().trim();
            if (!syncing && zone != null && !value.isEmpty() && !value.equals(zone.name())) {
                send(RackEdit.Op.RENAME_ZONE, brush, -1, value, new int[0]);
            }
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (isFocused() && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)) {
                commit();
                setFocused(false);
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public void setFocused(boolean focused) {
            if (!focused && isFocused()) {
                commit();
            }
            super.setFocused(focused);
        }
    }
}
