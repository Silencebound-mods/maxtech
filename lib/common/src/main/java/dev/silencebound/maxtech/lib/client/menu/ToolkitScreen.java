package dev.silencebound.maxtech.lib.client.menu;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentEnergyBar;
import dev.silencebound.maxtech.lib.api.client.gui.AccentPanel;
import dev.silencebound.maxtech.lib.api.client.gui.AccentProgress;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTank;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.IconButton;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.EnumValue;
import dev.silencebound.maxtech.lib.api.menu.FilterValue;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.LayoutPlan;
import dev.silencebound.maxtech.lib.api.menu.MenuChoice;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuSlotNote;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import dev.silencebound.maxtech.lib.api.menu.MenuValueView;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter;
import dev.silencebound.maxtech.lib.client.gui.OverItems;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs;
import dev.silencebound.maxtech.lib.api.client.gui.tab.LabelFlyout;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SettingsFlyout;
import dev.silencebound.maxtech.lib.api.client.gui.tab.TabColumn;
import dev.silencebound.maxtech.lib.api.client.gui.tab.TabbedScreen;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.menu.FlyoutSlot;
import dev.silencebound.maxtech.lib.api.menu.LabelValue;
import dev.silencebound.maxtech.lib.api.menu.MenuTab;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import dev.silencebound.maxtech.lib.api.menu.TabIcon;
import dev.silencebound.maxtech.lib.guide.GuidePages;
import dev.silencebound.maxtech.lib.menu.LabelPayload;
import java.util.function.BiPredicate;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;
import dev.silencebound.maxtech.lib.menu.DefinedMenu;
import dev.silencebound.maxtech.lib.menu.FilterDropPayload;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractWidget;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.InputWithModifiers;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The screen of a {@link MenuDefinition}: the Accent panel with the definition's title tab and theme, a frame behind
 * every slot, and its layout's boxes as Accent widgets (tank, energy and progress bars, which show their numbers as
 * tooltips) or text (labels, values and status lines, fitted into their boxes with the whole text as a tooltip, and
 * narrated after the title). The panel's size and every box come from {@link MenuDefinition#plan()}, so nothing here
 * moves with the text size: text too large for its box at the client's text size is drawn smaller. A click on a fluid
 * tank sends its bucket click to the server; a cycle button asks the server for the next or previous choice; a faces
 * node ({@link FacesWidget}) asks for a face's next or previous mode; a filter node ({@link FilterWidget} and two
 * toggles) asks for one edit of its filter. The definition's side tabs ({@link MenuDefinition#tabs()}) stand in one
 * column on the panel's right edge, only those present now: rows of cycle buttons, the side config's faces node, the
 * upgrade card slots, a button that opens a guide page and Lib's label flyout. A slot its notes dim
 * ({@code MenuDefinition.Builder.slotNotes}) is drawn under a dark shade, and its item's tooltip gets the note's line
 * in the warn colour. Lib binds it to each registered definition. Client only.
 */
public final class ToolkitScreen<H> extends TabbedScreen<DefinedMenu<H>> {
    /** Room between a status dot and its text. */
    private static final int DOT_GAP = 3;
    /** The line "label: choice" of a settings row's tooltip. */
    static final String ROW_KEY = "gui.maxtech_lib.tab.row";
    /** Whether a guide page exists, kept so the tab rule allocates nothing when read every tick. */
    private static final BiPredicate<ResourceLocation, ResourceLocation> PAGE_EXISTS = GuidePages::exists;
    /** The filter's allow and deny states: a tick and a cross. */
    private static final List<Icon> MODE_ICONS = List.of(
            Icon.glyph(".......#", "......#.", ".....#..", "#...#...", ".#.#....", "..#....."),
            Icon.glyph("#.....#", ".#...#.", "..#.#..", "...#...", "..#.#..", ".#...#.", "#.....#"));
    /** The shade over a dimmed slot: the panel's dark at about two thirds opacity. */
    private static final int DIM_SHADE = 0xAD101215;
    /** The components toggle: a stack with a tag on its corner. */
    private static final Icon COMPONENTS_ICON = Icon.glyph("####....", "#..#....", "#..#.###", "####.#.#", ".....###",
            "........");

    private final MenuDefinition<H> definition;
    private final AccentTheme theme;
    private final List<TankBox> tanks = new ArrayList<>();
    private final List<FilterWidget> filters = new ArrayList<>();
    /** The widest flyout content of the declared tabs, -1 for no tabs; the screen centres the panel with it. */
    private final int widestFlyout;
    private @Nullable AccentPanel panel;

    public ToolkitScreen(DefinedMenu<H> menu, Inventory inventory, Component title) {
        super(menu, inventory, title, menu.definition().plan().panelWidth(), menu.definition().plan().panelHeight());
        this.definition = menu.definition();
        this.theme = definition.theme();
        int widest = -1;
        for (MenuTab tab : definition.tabs()) {
            widest = Math.max(widest, declare(tab));
        }
        this.widestFlyout = widest;
    }

    /** Declares {@code tab} on the column; returns its flyout's content width (0 for none). */
    private int declare(MenuTab tab) {
        Icon icon = icon(tab.icon());
        Component title = Component.translatable(tab.titleKey());
        return switch (tab.content()) {
            case MenuTab.Rows rows -> {
                common(tabs().tab(tab.order(), icon, title, rowsFlyout(rows)), tab);
                yield SettingsFlyout.ROW_WIDTH;
            }
            case MenuTab.Sides sides -> {
                common(tabs().tab(tab.order(), icon, title, facesFlyout(sides.faces())), tab);
                yield sides.faces().width();
            }
            case MenuTab.Upgrades upgrades -> {
                tabs().upgrades(tab.order(), icon, title, menu.upgradeSlots(), menu.upgradesShown(), null, () -> 0);
                yield SideTabLayout.UPGRADES_MIN_WIDTH;
            }
            case MenuTab.Guide guide -> {
                common(tabs().action(tab.order(), icon, title, () -> GuidePages.open(guide.guide(), guide.page())),
                        tab);
                yield 0;
            }
            case MenuTab.Label label -> {
                common(tabs().tab(tab.order(), icon, title, labelFlyout(label.value())), tab);
                yield LabelFlyout.WIDTH;
            }
        };
    }

    /** The rules every declared tab shares: shown while present, the dot while changed. */
    private void common(TabColumn.Entry entry, MenuTab tab) {
        entry.shown(() -> tab.present(PAGE_EXISTS)).changed(() -> tab.changed(menu.values()));
    }

    private static Icon icon(TabIcon icon) {
        return switch (icon) {
            case TabIcon.Glyph glyph -> Icon.glyph(glyph.rows().toArray(String[]::new));
            case TabIcon.Sprite sprite -> Icon.sprite(sprite.sprite(), sprite.width(), sprite.height());
            case TabIcon.Item item -> Icon.item(new ItemStack(item.item().get()));
        };
    }

    /** Layout C: section headers and one-line rows of compact cycle buttons. */
    private SettingsFlyout rowsFlyout(MenuTab.Rows rows) {
        SettingsFlyout flyout = new SettingsFlyout(SettingsFlyout.ROW_WIDTH);
        for (MenuTab.Row row : rows.rows()) {
            switch (row) {
                case MenuTab.Header header -> flyout.header(Component.translatable(header.key()));
                case MenuTab.Setting setting -> addRow(flyout, setting);
            }
        }
        return flyout;
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // MenuDefinition.Builder.cycle builds actions over MenuChoice enums
    private void addRow(SettingsFlyout flyout, MenuTab.Setting setting) {
        new SettingRow(setting, (CycleAction) setting.action()).addTo(flyout);
    }

    /** One settings row: its label, the choice names and the clicks that ask the server for the next one. */
    @SuppressWarnings("EnumOrdinal") // names index the constants, which are in ordinal order
    private final class SettingRow<E extends Enum<E> & MenuChoice> {
        private final MenuTab.Setting setting;
        private final CycleAction<E> action;
        private final Component label;
        private final Component[] names;

        SettingRow(MenuTab.Setting setting, CycleAction<E> action) {
            this.setting = setting;
            this.action = action;
            this.label = Component.translatable(setting.labelKey());
            List<E> constants = action.constants();
            names = new Component[constants.size()];
            for (int i = 0; i < names.length; i++) {
                names[i] = Component.translatable(constants.get(i).translationKey());
            }
        }

        void addTo(SettingsFlyout flyout) {
            flyout.row(label, () -> names[current().ordinal()], () -> ask(action.next(current())),
                    () -> ask(action.previous(current())), () -> current().ordinal(), this::tooltip,
                    () -> setting.enabledIn(menu.values()), () -> true);
        }

        private E current() {
            return menu.values().get(action.value());
        }

        private Component tooltip(int ordinal) {
            E choice = action.constants().get(ordinal);
            MutableComponent text = Component.translatable(ROW_KEY, label, names[ordinal]);
            String rowHint = setting.labelKey() + ".hint";
            if (I18n.exists(rowHint)) {
                text.append(CommonComponents.NEW_LINE).append(Component.translatable(rowHint));
            }
            if (I18n.exists(choice.hintKey())) {
                text.append(CommonComponents.NEW_LINE).append(Component.translatable(choice.hintKey()));
            }
            return text;
        }

        private void ask(E choice) {
            send(menu.cycleButton(action, choice));
        }
    }

    /** Lib's label flyout over the synced label; each edit goes to the server. */
    private LabelFlyout labelFlyout(LabelValue value) {
        return new LabelFlyout(new LabelFlyout.Binding() {
            @Override
            public LabelFlyout.Label start() {
                MachineLabel label = menu.values().label(value);
                return new LabelFlyout.Label(label.text(), label.colour());
            }

            @Override
            public void change(LabelFlyout.Label label) {
                Platform.get().network().sendToServer(
                        new LabelPayload(menu.containerId, MachineLabel.of(label.text(), label.colour())));
            }
        });
    }

    /** The side config tab's flyout over {@code faces}. */
    private SideTabs.Flyout facesFlyout(Layout.Faces faces) {
        return new SideTabs.Flyout() {
            @Override
            public int width() {
                return faces.width();
            }

            @Override
            public int height() {
                return faces.height();
            }

            @Override
            public void init(SideTabs.Rect content, Consumer<AbstractWidget> add) {
                add.accept(new FacesWidget(content.x(), content.y(), faces, menu, theme));
            }
        };
    }

    /** Binds {@code definition}'s menu type to this screen; Lib's client entrypoint hands it every registration. */
    @SuppressWarnings("unchecked") // a definition's registered type builds DefinedMenu<H> menus
    public static void bind(MenuDefinition<?> definition) {
        Supplier<MenuType<DefinedMenu<Object>>> type = () -> (MenuType<DefinedMenu<Object>>) definition.type().get();
        Platform.get().menus().<DefinedMenu<Object>, ToolkitScreen<Object>>registerScreen(definition.modId(), type,
                ToolkitScreen::new);
    }

    /**
     * Centred with the title tab kept on the screen; with tabs, the panel, the tab column and the widest flyout are
     * centred together, so the flyouts fit beside the panel on the smallest GUI the definition's check allows.
     */
    @Override
    protected void placePanel() {
        topPos = Accent.top(height, imageHeight);
        if (widestFlyout >= 0) {
            int extra = SideTabs.GAP + SideTabs.TAB + SideTabs.GAP
                    + (widestFlyout > 0 ? SideTabs.outerWidth(widestFlyout) : 0);
            leftPos = Math.max(0, (width - imageWidth - extra) / 2);
        }
    }

    @Override
    protected void init() {
        super.init();
        panel = AccentPanel.of(leftPos, topPos, imageWidth, imageHeight, title).theme(theme);
        tanks.clear();
        filters.clear();
        MenuValueView values = menu.values();
        for (LayoutPlan.Box box : definition.plan().boxes()) {
            int x = leftPos + box.x();
            int y = topPos + box.y();
            switch (box.node()) {
                case Layout.Tank tank -> {
                    ResourceType<?> kind = values.kind(tank.value());
                    AmountUnit emptyUnit = kind != null ? kind.unit() : AmountUnit.MILLIBUCKETS;
                    AccentTank widget = addRenderableWidget(new AccentTank(x, y, box.width(), box.height(), theme,
                            emptyUnit, () -> values.resource(tank.value()), () -> values.amount(tank.value()),
                            () -> values.capacity(tank.value())));
                    tanks.add(new TankBox(widget, menu.tankButton(tank.value())));
                }
                case Layout.Energy energy -> addRenderableWidget(new AccentEnergyBar(x, y, box.width(), box.height(),
                        theme, () -> values.stored(energy.value()), () -> values.capacity(energy.value())));
                case Layout.Progress progress -> addRenderableWidget(new AccentProgress(x, y, shape(progress.shape()),
                        theme, () -> values.current(progress.value()), () -> values.total(progress.value())));
                case Layout.CycleButton button -> addRenderableWidget(cycleButton(button, x, y, box));
                case Layout.Faces faces -> addRenderableWidget(new FacesWidget(x, y, faces, menu, theme));
                case Layout.Filter filter -> addFilter(filter, x, y);
                default -> {
                }
            }
        }
    }

    /** A filter node: its cells, then the allow/deny and components toggles below them. */
    private void addFilter(Layout.Filter node, int x, int y) {
        FilterValue value = node.value();
        filters.add(addRenderableWidget(new FilterWidget(x, y, node, menu, theme)));
        int buttonsY = y + node.buttonsY();
        addRenderableWidget(IconButton.cycle(x, buttonsY, MODE_ICONS,
                () -> menu.values().filter(value).mode() == PortFilter.Mode.ALLOW ? 0 : 1,
                state -> Component.translatable(state == 0 ? FilterTexts.ALLOW_KEY : FilterTexts.DENY_KEY), forward -> {
                    boolean allow = menu.values().filter(value).mode() == PortFilter.Mode.ALLOW;
                    send(menu.filterButton(value, allow ? MenuDefinition.Filter.DENY : MenuDefinition.Filter.ALLOW));
                }).theme(theme));
        addRenderableWidget(IconButton.toggle(x + IconButton.SIZE + Layout.SMALL_GAP, buttonsY, COMPONENTS_ICON,
                () -> menu.values().filter(value).matchComponents(),
                () -> Component.translatable(menu.values().filter(value).matchComponents()
                        ? FilterTexts.COMPONENTS_ON_KEY
                        : FilterTexts.COMPONENTS_OFF_KEY),
                () -> send(menu.filterButton(value,
                        menu.values().filter(value).matchComponents()
                                ? MenuDefinition.Filter.COMPONENTS_OFF
                                : MenuDefinition.Filter.COMPONENTS_ON)))
                .theme(theme));
    }

    private void send(int button) {
        if (button >= 0 && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        }
    }

    /**
     * Where a recipe viewer may drop an item: every ghost slot of the screen's filter nodes, in screen coordinates.
     * Rebuilt on each call; for drags only.
     */
    public List<FilterTarget> filterTargets() {
        List<FilterTarget> out = new ArrayList<>();
        for (FilterWidget widget : filters) {
            FilterValue value = widget.value();
            for (int slot = 0; slot < value.slots(); slot++) {
                int[] area = widget.slotArea(slot);
                out.add(new FilterTarget(new Rect2i(area[0], area[1], area[2], area[3]), value, slot));
            }
        }
        return out;
    }

    /** Asks the server to name {@code key} in {@code target}'s ghost slot, as a recipe viewer's drop does. */
    public void dropOnFilter(FilterTarget target, ItemKey key) {
        Platform.get().network().sendToServer(
                new FilterDropPayload(menu.containerId, target.filter().filterIndex(), target.slot(), key));
    }

    /**
     * A ghost slot a recipe viewer may drop an item on.
     *
     * @param area
     *            the slot's item area in screen coordinates
     * @param filter
     *            the filter it belongs to
     * @param slot
     *            the ghost slot
     */
    public record FilterTarget(Rect2i area, FilterValue filter, int slot) {
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // MenuDefinition.Builder.cycle builds actions over MenuChoice enums
    private CycleButtonWidget cycleButton(Layout.CycleButton node, int x, int y, LayoutPlan.Box box) {
        return new CycleButtonWidget(x, y, box.width(), box.height(), (CycleAction) node.action(), node.key());
    }

    /**
     * A cycle button: the current choice as the label, a left click or Enter asks for the next one, a right click for
     * the previous; the tooltip and the narration name what it sets.
     */
    @SuppressWarnings("EnumOrdinal") // names and tooltip keys index the choices, which are in ordinal order
    private final class CycleButtonWidget<E extends Enum<E> & MenuChoice> extends AccentButton {
        private final CycleAction<E> action;
        private final String key;
        private final Component[] names;

        CycleButtonWidget(int x, int y, int width, int height, CycleAction<E> action, String key) {
            super(x, y, width, height, Component.empty(), () -> {
            });
            this.action = action;
            this.key = key;
            List<E> constants = action.constants();
            names = new Component[constants.size()];
            for (int i = 0; i < names.length; i++) {
                names[i] = Component.translatable(constants.get(i).translationKey());
            }
            label(() -> names[current().ordinal()]);
            tooltip(() -> current().ordinal(), ordinal -> {
                E choice = action.constants().get(ordinal);
                return Component.empty().append(line(choice)).append(CommonComponents.NEW_LINE)
                        .append(Component.translatable(choice.hintKey()));
            });
            onRightClick(() -> ask(action.previous(current())));
            theme(theme);
        }

        private E current() {
            return menu.values().get(action.value());
        }

        private MutableComponent line(E choice) {
            return Component.translatable(key, names[choice.ordinal()]);
        }

        private void ask(E choice) {
            int id = menu.cycleButton(action, choice);
            if (id >= 0 && minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            }
        }

        @Override
        public void onPress(InputWithModifiers input) {
            ask(action.next(current()));
        }

        @Override
        protected MutableComponent createNarrationMessage() {
            return wrapDefaultNarrationMessage(line(current()));
        }
    }

    private static AccentProgress.Shape shape(Layout.ProgressShape shape) {
        return switch (shape) {
            case ARROW -> AccentProgress.Shape.ARROW;
            case FLAME -> AccentProgress.Shape.FLAME;
        };
    }

    private static AccentStatus status(MenuStatus.Tone tone) {
        return switch (tone) {
            case OK -> AccentStatus.OK;
            case WARN -> AccentStatus.WARN;
            case ERROR -> AccentStatus.ERROR;
            case OFF -> AccentStatus.OFF;
        };
    }

    /** The panel and a frame behind every slot on it; upgrade slots get theirs from their flyout. */
    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        AccentPanel shown = panel;
        if (shown != null) {
            shown.draw(graphics, font, mouseX, mouseY);
        }
        for (Slot slot : menu.slots) {
            if (!(slot instanceof FlyoutSlot)) {
                Accent.slot(graphics, leftPos + slot.x, topPos + slot.y);
            }
        }
    }

    /**
     * Labels, values and status lines, relative to the panel; vanilla's title and inventory labels are not drawn.
     */
    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        dimSlots(graphics);
        MenuValueView values = menu.values();
        for (LayoutPlan.Box box : definition.plan().boxes()) {
            switch (box.node()) {
                case Layout.Label label ->
                    boxText(graphics, Component.translatable(label.key()), box.x(), box, mouseX, mouseY);
                case Layout.Value value -> {
                    if (value.shownIn(values)) {
                        boxText(graphics, valueText(values, value), box.x(), box, mouseX, mouseY);
                    }
                }
                case Layout.Status line -> {
                    MenuStatus state = current(values, line.value());
                    if (!state.shown()) {
                        continue;
                    }
                    float scale = BoxText.factor(font.lineHeight, box.height(), TextScale.factor());
                    int textHeight = (int) Math.ceil(font.lineHeight * scale) - 1;
                    AccentStatus.dot(graphics, box.x(), AccentStatus.dotY(box.y() + BoxText.TOP, textHeight),
                            status(state.tone()).colour());
                    boxText(graphics, Component.translatable(state.translationKey()),
                            box.x() + AccentStatus.SIZE + DOT_GAP, box, mouseX, mouseY);
                }
                default -> {
                }
            }
        }
    }

    /** Shades the slots their notes dim, over the items (vanilla has drawn them by now, at z +150 and more). */
    private void dimSlots(GuiGraphicsExtractor graphics) {
        boolean pushed = false;
        for (Slot slot : menu.slots) {
            if (slot.isActive() && menu.dimmed(slot) != null) {
                if (!pushed) {
                    OverItems.push(graphics);
                    pushed = true;
                }
                graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, DIM_SHADE);
            }
        }
        if (pushed) {
            OverItems.pop(graphics);
        }
    }

    /** A dimmed slot's item tooltip ends with the note's line in the warn colour. */
    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = super.getTooltipFromContainerItem(stack);
        Slot hovered = hoveredSlot;
        MenuSlotNote note = hovered != null ? menu.dimmed(hovered) : null;
        if (note == null) {
            return lines;
        }
        List<Component> out = new ArrayList<>(lines);
        out.add(noteLine(note));
        return out;
    }

    private static Component noteLine(MenuSlotNote note) {
        List<String> keys = note.argumentKeys();
        Object[] args = new Object[keys.size()];
        for (int i = 0; i < args.length; i++) {
            args[i] = Component.translatable(keys.get(i));
        }
        return Component.translatable(note.translationKey(), args).withColor(AccentStatus.WARN.colour());
    }

    private static Component valueText(MenuValueView values, Layout.Value value) {
        return Component.translatable(value.key(), values.get(value.value()));
    }

    /**
     * Draws {@code text} from {@code x} to the right edge of {@code box}: cut with the whole text as a tooltip when too
     * wide, and drawn smaller than the client's text size when that would be taller than the box.
     */
    private void boxText(GuiGraphicsExtractor graphics, Component text, int x, LayoutPlan.Box box, int mouseX,
            int mouseY) {
        int width = box.width() - (x - box.x());
        int y = box.y() + BoxText.TOP;
        float wanted = TextScale.factor();
        float shrink = BoxText.factor(font.lineHeight, box.height(), wanted) / wanted;
        if (shrink >= 1.0F) {
            Accent.text(graphics, font, text, x, y, width, Accent.theme(theme).text(), mouseX, mouseY);
            return;
        }
        // Accent.text draws at the client's size inside this pose and maps the mouse through it for the tooltip.
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(shrink, shrink);
        Accent.text(graphics, font, text, 0, 0, (int) Math.floor(width / shrink), Accent.theme(theme).text(), mouseX,
                mouseY);
        graphics.pose().popMatrix();
    }

    /** The title, then every label, value and status line in layout order, then the focused widget. */
    @Override
    protected void updateNarrationState(NarrationElementOutput output) {
        MenuValueView values = menu.values();
        List<Component> parts = new ArrayList<>();
        parts.add(getNarrationMessage());
        for (LayoutPlan.Box box : definition.plan().boxes()) {
            switch (box.node()) {
                case Layout.Label label -> parts.add(Component.translatable(label.key()));
                case Layout.Value value -> {
                    if (value.shownIn(values)) {
                        parts.add(valueText(values, value));
                    }
                }
                case Layout.Status line -> {
                    MenuStatus state = current(values, line.value());
                    if (state.shown()) {
                        parts.add(Component.translatable(state.translationKey()));
                    }
                }
                default -> {
                }
            }
        }
        output.add(NarratedElementType.TITLE, CommonComponents.joinForNarration(parts.toArray(Component[]::new)));
        updateNarratedWidget(output);
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // the definition refuses status lines over other enums
    private static MenuStatus current(MenuValueView values, EnumValue<?> value) {
        return (MenuStatus) values.get((EnumValue) value);
    }

    /**
     * A click on a fluid tank (not under the side tabs) moves fluid between the carried container and the tank, on the
     * server.
     */
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && minecraft != null && minecraft.gameMode != null
                && !tabs().contains(event.x(), event.y())) {
            for (TankBox tank : tanks) {
                if (tank.button() >= 0 && tank.widget().isMouseOver(event.x(), event.y())
                        && !menu.getCarried().isEmpty()) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, tank.button());
                    ExtractWidget.playButtonClickSound(minecraft.getSoundManager());
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private record TankBox(AccentTank widget, int button) {
    }
}
