package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.condition.ConditionMenu;
import dev.silencebound.maxtech.storage.controller.alarm.AlarmTexts;
import dev.silencebound.maxtech.storage.devicetab.client.DeviceScreen;
import dev.silencebound.maxtech.storage.display.DisplayChartSave;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayControls;
import dev.silencebound.maxtech.storage.display.DisplayMenu;
import dev.silencebound.maxtech.storage.display.DisplayPreset;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayStyles;
import dev.silencebound.maxtech.storage.display.DisplayTargetSave;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.StyleTexts;
import dev.silencebound.maxtech.storage.display.crafting.CraftingTexts;
import dev.silencebound.maxtech.storage.display.material.MaterialTexts;
import dev.silencebound.maxtech.storage.display.production.ProductionTexts;
import dev.silencebound.maxtech.storage.display.task.TaskTexts;
import dev.silencebound.maxtech.storage.history.ChartValue;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.machine.client.MenuClick;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A screen's settings GUI in the Accent Frame style, in three views. A display with default settings opens on the
 * preset grid (one click sets source, style and window). The settings view shows a live preview of the face, painted by
 * {@link ScreenPainter}, and only the controls the source and style use ({@link DisplayControls}); its source button
 * opens the grouped source picker. Everything it changes is a menu button click; the server decides. Client only.
 */
public final class DisplayScreen extends DeviceScreen<DisplayMenu> {
    private enum View {
        PRESETS, SETTINGS, SOURCES
    }

    private static final int PREVIEW_Y = 8;
    private static final int PREVIEW_W = 160;
    private static final int PREVIEW_H = 36;
    /** GUI pixels per block of the preview's face, so a 160 px preview is a two block wide screen. */
    private static final float PREVIEW_SCALE = 80F;
    private static final int ROW_SOURCE = 47;
    private static final int ROW_MODE = 65;
    private static final int ROW_WINDOW = 101;
    private static final int ROW_TARGET = 101;
    private static final int ROW_EXTRA = 119;
    private static final int HEIGHT = 16;
    private static final int PRESET_TOP = 26;
    private static final int PRESET_STEP = 20;
    private static final int PICKER_BUTTON = 14;
    private static final int PICKER_LABEL = 9;

    private View view = View.SETTINGS;
    private boolean viewChosen;
    private final List<AbstractWidget> presetWidgets = new ArrayList<>();
    private final List<AbstractWidget> pickerWidgets = new ArrayList<>();
    /** The picker's group labels with their y, filled with its buttons. */
    private final List<Component> pickerLabels = new ArrayList<>();
    private final List<Integer> pickerLabelY = new ArrayList<>();
    private @Nullable AbstractWidget sourceButton;
    private @Nullable AbstractWidget presetsButton;
    private @Nullable AbstractWidget modeButton;
    private @Nullable AbstractWidget accentButton;
    private @Nullable AccentButton nextTag;
    private @Nullable AccentButton editText;
    private @Nullable AccentButton editTasks;
    private @Nullable AccentButton editList;
    private @Nullable AccentButton interval;
    private @Nullable EditBox chartValue;
    /** The chart value last sent or loaded, so closing the screen sends only a change. */
    private String sentChartValue = "";
    private boolean chartValueBad;
    private @Nullable AccentButton window;
    private @Nullable AccentButton light;
    private @Nullable EditBox targetBox;
    /** The target last sent or loaded, as typed. */
    private String sentTarget = "";
    private boolean targetBad;

    public DisplayScreen(DisplayMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, DisplayMenu.WIDTH, DisplayMenu.HEIGHT);
        this.titleLabelY = -100;
    }

    @Override
    protected void init() {
        super.init();
        if (!viewChosen && minecraft != null && minecraft.level != null) {
            viewChosen = true;
            view = menu.clientSettings(minecraft.level).equals(DisplaySettings.DEFAULT) ? View.PRESETS : View.SETTINGS;
        }
        presetWidgets.clear();
        pickerWidgets.clear();
        pickerLabels.clear();
        pickerLabelY.clear();
        initSettings();
        initPresets();
        initPicker();
    }

    private void initSettings() {
        sourceButton = button(8, ROW_SOURCE, 108, () -> setView(View.SOURCES), () -> Component
                .translatable(DisplayContent.SOURCE_KEY, Component.translatable(menu.source().translationKey())));
        presetsButton = button(120, ROW_SOURCE, 48, () -> setView(View.PRESETS),
                () -> Component.translatable(DisplayContent.PRESETS_KEY));
        modeButton = add(8, ROW_MODE, 100, DisplayMenu.CYCLE_MODE,
                () -> Component.translatable(menu.mode().translationKey()));
        accentButton = add(112, ROW_MODE, 56, DisplayMenu.CYCLE_ACCENT,
                () -> Component.translatable(DisplayContent.ACCENT_KEY));
        nextTag = add(128, DisplayMenu.SLOT_Y, 40, DisplayMenu.NEXT_TAG, () -> Component.literal(">"));
        window = add(8, ROW_WINDOW, 100, DisplayMenu.CYCLE_WINDOW,
                () -> menu.source() == DisplaySourceKind.HISTORY
                        ? Component.translatable(DisplayContent.CHART_WINDOW_KEY, menu.chartHours())
                        : Component.translatable(DisplayContent.WINDOW_KEY, menu.windowSeconds()));
        editText = edit(Component.translatable(DisplayContent.EDIT_TEXT_KEY), () -> new DisplayTextScreen(menu, this));
        editTasks = edit(Component.translatable(TaskTexts.EDIT_TASKS), () -> new TaskBoardScreen(menu, this));
        editList = edit(Component.translatable(MaterialTexts.EDIT), () -> new MaterialListScreen(menu, this));
        interval = add(112, ROW_WINDOW, 56, DisplayMenu.CYCLE_INTERVAL,
                () -> Component.translatable(DisplayContent.CHART_INTERVAL_KEY, intervalText(menu.chartInterval())));
        EditBox box = new EditBox(font, leftPos + 9, topPos + DisplayMenu.SLOT_Y + 1, 158, 14, Component.empty());
        box.setMaxLength(ChartValue.MAX_LENGTH);
        box.setHint(Component.translatable(DisplayContent.CHART_VALUE_HINT_KEY));
        box.setTooltip(Tooltip.create(Component.translatable(DisplayContent.CHART_VALUE_TIP_KEY)));
        if (minecraft != null && minecraft.level != null) {
            sentChartValue = menu.clientSettings(minecraft.level).chart().value();
        }
        box.setValue(sentChartValue);
        box.setResponder(text -> chartValueBad = !text.isBlank() && ChartValue.parse(text).isEmpty());
        chartValue = addRenderableWidget(box);
        light = add(8, ROW_EXTRA, 160, DisplayMenu.CYCLE_LIGHT, () -> Component.translatable(StyleTexts.LIGHT,
                menu.lightWarn(), menu.lightBad(),
                Component.translatable(menu.lightLowBad() ? StyleTexts.LIGHT_EMPTYING : StyleTexts.LIGHT_FILLING)));
        EditBox target = new EditBox(font, leftPos + 9, topPos + ROW_TARGET + 1, 158, 14, Component.empty());
        target.setMaxLength(DisplayTargetSave.MAX_LENGTH);
        target.setHint(Component.translatable(StyleTexts.TARGET_HINT));
        target.setTooltip(Tooltip.create(Component.translatable(StyleTexts.TARGET_TIP)));
        if (minecraft != null && minecraft.level != null) {
            long amount = menu.clientSettings(minecraft.level).style().target();
            sentTarget = amount == 0 ? "" : Long.toString(amount);
        }
        target.setValue(sentTarget);
        target.setResponder(text -> targetBad = DisplayStyles.parseAmount(text) < 0);
        targetBox = addRenderableWidget(target);
    }

    /** The ten presets, two columns, and a way past them to the settings. */
    private void initPresets() {
        DisplayPreset[] presets = DisplayPreset.values();
        for (int i = 0; i < presets.length; i++) {
            DisplayPreset preset = presets[i];
            int id = DisplayMenu.PRESET_BASE + i;
            AccentButton button = new AccentButton(leftPos + 8 + i % 2 * 82, topPos + PRESET_TOP + i / 2 * PRESET_STEP,
                    78, HEIGHT, Component.translatable(preset.translationKey()), () -> {
                        MenuClick.send(menu, id);
                        setView(View.SETTINGS);
                    });
            button.setTooltip(Tooltip.create(Component.translatable(DisplayContent.PRESET_TIP_KEY,
                    Component.translatable(preset.source().translationKey()),
                    Component.translatable(preset.mode().translationKey()))));
            presetWidgets.add(addRenderableWidget(button));
        }
        int below = PRESET_TOP + (presets.length + 1) / 2 * PRESET_STEP + 4;
        presetWidgets.add(addRenderableWidget(new AccentButton(leftPos + 8, topPos + below, 160, HEIGHT,
                Component.translatable(DisplayContent.OTHER_KEY), () -> setView(View.SETTINGS))));
    }

    /** The grouped source picker: one click picks a source and goes back to the settings. */
    private void initPicker() {
        int y = PREVIEW_Y;
        for (DisplayControls.Group group : DisplayControls.Group.values()) {
            pickerLabels.add(Component.translatable(group.translationKey()));
            pickerLabelY.add(y);
            y += PICKER_LABEL;
            List<DisplaySourceKind> sources = group.sources();
            for (int i = 0; i < sources.size(); i++) {
                DisplaySourceKind source = sources.get(i);
                int id = DisplayMenu.SOURCE_BASE + source.id();
                AccentButton button = new AccentButton(leftPos + 8 + i % 3 * 54,
                        topPos + y + i / 3 * (PICKER_BUTTON + 1), 52, PICKER_BUTTON,
                        Component.translatable(source.translationKey()), () -> {
                            MenuClick.send(menu, id);
                            setView(View.SETTINGS);
                        });
                BooleanSupplier current = () -> menu.source() == source;
                pickerWidgets.add(addRenderableWidget(button.lit(current)));
            }
            y += (sources.size() + 2) / 3 * (PICKER_BUTTON + 1) + 2;
        }
        pickerWidgets.add(addRenderableWidget(new AccentButton(leftPos + 8, topPos + y, 160, PICKER_BUTTON,
                Component.translatable(DisplayContent.BACK_KEY), () -> setView(View.SETTINGS))));
    }

    private void setView(View next) {
        view = next;
        menu.setSlotHidden(next != View.SETTINGS);
    }

    /** The settings as the menu's synced data and the client's copy know them. */
    private DisplaySettings current() {
        DisplaySettings settings = minecraft != null && minecraft.level != null
                ? menu.clientSettings(minecraft.level)
                : DisplaySettings.DEFAULT;
        return settings.withSource(menu.source()).withMode(menu.mode()).withWindow(menu.windowSeconds())
                .withAccent(menu.accent());
    }

    /** Sends the typed target if it changed and parses; the server checks it again. */
    private void sendTarget() {
        EditBox box = targetBox;
        if (box == null || !DisplayControls.usesTarget(current())) {
            return;
        }
        String text = box.getValue().strip();
        if (text.equals(sentTarget) || DisplayStyles.parseAmount(text) < 0) {
            return;
        }
        sentTarget = text;
        Platform.get().network().sendToServer(new DisplayTargetSave(menu.containerId, text));
    }

    /** {@code ticks} as seconds or minutes. */
    static Component intervalText(int ticks) {
        return ticks < 1200
                ? Component.translatable(DisplayContent.CHART_SECONDS_KEY, ticks / 20)
                : Component.translatable(DisplayContent.CHART_MINUTES_KEY, ticks / 1200);
    }

    /** Sends the typed chart value if it changed and parses; the server checks it again. */
    private void sendChartValue() {
        EditBox box = chartValue;
        if (box == null || menu.source() != DisplaySourceKind.HISTORY) {
            return;
        }
        String text = box.getValue().strip();
        if (text.equals(sentChartValue) || (!text.isEmpty() && ChartValue.parse(text).isEmpty())) {
            return;
        }
        sentChartValue = text;
        Platform.get().network().sendToServer(new DisplayChartSave(menu.containerId, text));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        EditBox box = chartValue;
        if (box != null && !(box.isFocused() && box.visible)) {
            box = targetBox;
        }
        if (box != null && box.isFocused() && box.visible) {
            if (event.isConfirmation()) {
                sendChartValue();
                sendTarget();
                box.setFocused(false);
                setFocused(null);
                return true;
            }
            if (!event.isEscape()) {
                // Typing goes to the box, not to the inventory key binding.
                box.keyPressed(event);
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        sendChartValue();
        sendTarget();
        menu.setSlotHidden(false);
        super.removed();
    }

    private AccentButton add(int x, int y, int width, int id, Supplier<Component> label) {
        return addRenderableWidget(MenuClick.button(leftPos + x, topPos + y, width, HEIGHT, label, menu, id));
    }

    /** A button that only changes this screen. */
    private AccentButton button(int x, int y, int width, Runnable action, Supplier<Component> label) {
        return addRenderableWidget(
                new AccentButton(leftPos + x, topPos + y, width, HEIGHT, label.get(), action).label(label));
    }

    /** A button that opens an editor over the still open menu: the text editor, the task board or the list. */
    private AccentButton edit(Component label, Supplier<Screen> editor) {
        return addRenderableWidget(new AccentButton(leftPos + 8, topPos + ROW_WINDOW, 160, HEIGHT, label, () -> {
            if (minecraft != null) {
                minecraft.setScreen(editor.get());
            }
        }));
    }

    private static void show(@Nullable AbstractWidget widget, boolean visible) {
        if (widget != null) {
            widget.visible = visible;
        }
    }

    /** Shows the widgets of the view and, in the settings view, only those the source and style use. */
    private void arrange() {
        boolean settingsView = view == View.SETTINGS;
        DisplaySettings settings = current();
        DisplaySourceKind source = settings.source();
        boolean chart = DisplayControls.isChart(settings);
        boolean target = DisplayControls.usesTarget(settings);
        DisplayControls.Editor editor = DisplayControls.editor(source);
        for (AbstractWidget widget : presetWidgets) {
            widget.visible = view == View.PRESETS;
        }
        for (AbstractWidget widget : pickerWidgets) {
            widget.visible = view == View.SOURCES;
        }
        show(sourceButton, settingsView);
        show(presetsButton, settingsView);
        show(accentButton, settingsView);
        show(modeButton, settingsView && DisplayControls.hasModes(source));
        show(nextTag, settingsView && source == DisplaySourceKind.TAG_COUNT);
        show(editText, settingsView && editor == DisplayControls.Editor.TEXT);
        show(editTasks, settingsView && editor == DisplayControls.Editor.TASKS);
        show(editList, settingsView && editor == DisplayControls.Editor.LIST);
        show(interval, settingsView && chart);
        show(window, settingsView && (chart || DisplayControls.usesWindow(settings)));
        AccentButton windowButton = window;
        if (windowButton != null) {
            // Next to nothing but the target box, so the time-left face puts its window below it.
            windowButton.setY(topPos + (target ? ROW_EXTRA : ROW_WINDOW));
        }
        show(light, settingsView && DisplayControls.usesLight(settings));
        show(chartValue, settingsView && chart);
        show(targetBox, settingsView && target);
        EditBox box = chartValue;
        if (box != null) {
            box.setTextColor(chartValueBad ? 0xFFFF6060 : AccentFrame.TEXT);
        }
        EditBox targetEdit = targetBox;
        if (targetEdit != null) {
            targetEdit.setTextColor(targetBad ? 0xFFFF6060 : AccentFrame.TEXT);
        }
        menu.setSlotHidden(!settingsView);
    }

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        arrange();
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        for (Slot slot : menu.slots) {
            if (slot.isActive()) {
                AccentFrame.slot(graphics, leftPos + slot.x, topPos + slot.y);
            }
        }
        if (view == View.SETTINGS) {
            extractPreview(graphics);
            // The accent swatch inside the colour button.
            int colour = 0xFF000000
                    | DisplaySettings.ACCENTS.getInt(Math.clamp(menu.accent(), 0, DisplaySettings.ACCENTS.size() - 1));
            graphics.fill(leftPos + 158, topPos + ROW_MODE + 4, leftPos + 166, topPos + ROW_MODE + 12, colour);
        }
    }

    /**
     * The face as it looks in the world, from the settings now and the latest values the client has: the painter of the
     * world's faces drawn into a picture-in-picture. Before the display's first update there is no data to draw.
     */
    private void extractPreview(GuiGraphicsExtractor graphics) {
        int x = leftPos + 8;
        int y = topPos + PREVIEW_Y;
        graphics.fill(x, y, x + PREVIEW_W, y + PREVIEW_H, AccentFrame.SLOT_EDGE);
        graphics.fill(x + 1, y + 1, x + PREVIEW_W - 1, y + PREVIEW_H - 1, 0xFF0A1418);
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        DisplayView shown = menu.clientView(minecraft.level);
        DisplaySettings settings = current();
        if (shown == null || shown.status() == DisplayUpdate.NO_DATA) {
            AccentFrame.text(graphics, font, Component.translatable(DisplayContent.NO_PREVIEW_KEY), x + 4,
                    y + PREVIEW_H / 2 - 4, PREVIEW_W - 8, AccentFrame.LABEL, -1, -1);
            return;
        }
        long gameTime = minecraft.level.getGameTime();
        if (settings.source() != DisplaySourceKind.HISTORY) {
            // The world's renderer samples only while it draws this screen; the preview keeps the window going too.
            shown.sample(gameTime, Math.max(1, settings.windowSeconds() * 20 / DisplayView.SAMPLES));
        }
        graphics.submitPictureInPictureRenderState(new DisplayPreviewState(settings, shown, gameTime, x + 1, y + 1,
                x + PREVIEW_W - 1, y + PREVIEW_H - 1, PREVIEW_SCALE, graphics.peekScissorStack()));
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        switch (view) {
            case PRESETS -> AccentFrame.text(graphics, font, Component.translatable(DisplayContent.PRESETS_TITLE_KEY),
                    8, PREVIEW_Y + 4, imageWidth - 16, AccentFrame.TEXT, xm, ym);
            case SOURCES -> {
                for (int i = 0; i < pickerLabels.size(); i++) {
                    AccentFrame.text(graphics, font, pickerLabels.get(i), 8, pickerLabelY.get(i), imageWidth - 16,
                            AccentFrame.LABEL, xm, ym);
                }
                return;
            }
            case SETTINGS -> settingsLabels(graphics, xm, ym);
        }
    }

    private void settingsLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        DisplaySettings settings = current();
        if (DisplayControls.isChart(settings)) {
            EditBox box = chartValue;
            if (chartValueBad && box != null) {
                AccentFrame.text(graphics, font,
                        Component.translatable(DisplayContent.CHART_BAD_VALUE_KEY, box.getValue()), 8, ROW_WINDOW + 20,
                        imageWidth - 16, 0xFFFF6060, xm, ym);
            }
        } else {
            AccentButton button = nextTag;
            int right = button != null && button.visible ? button.getX() - leftPos - 4 : imageWidth - 8;
            int left = DisplayControls.usesItem(settings.source()) ? 30 : 8;
            AccentFrame.text(graphics, font, subject(), left, DisplayMenu.SLOT_Y + 4, right - left, AccentFrame.LABEL,
                    xm, ym);
        }
        if (!DisplayControls.usesTarget(settings) && !DisplayControls.isChart(settings)
                && DisplayControls.hasModes(settings.source()) && menu.graphsLocked()) {
            AccentFrame.text(graphics, font, Component.translatable(DisplayContent.GRAPHS_LOCKED_KEY), 8, ROW_EXTRA + 4,
                    imageWidth - 16, AccentFrame.LABEL, xm, ym);
        }
    }

    /** What the screen counts: the item, or the tag picked from the item's tags; a hint for the other sources. */
    private Component subject() {
        ItemStack item = menu.countedItem();
        return switch (menu.source()) {
            case ITEM_COUNT ->
                item.isEmpty() ? Component.translatable(DisplayContent.NOTHING_KEY) : item.getHoverName();
            case TAG_COUNT -> tagName(item);
            case LOGIC_NOTICES -> Component.translatable(DisplayContent.NOTICES_HINT_KEY);
            case TEXT -> Component.translatable(DisplayContent.TEXT_HINT_KEY);
            case TASK_BOARD -> Component.translatable(TaskTexts.HINT);
            case ALARMS -> Component.translatable(AlarmTexts.HINT);
            case MATERIAL_LIST -> Component.translatable(MaterialTexts.HINT);
            case PRODUCTION -> Component.translatable(ProductionTexts.HINT);
            case CRAFTING_STATUS -> Component.translatable(CraftingTexts.HINT);
            default -> Component.empty();
        };
    }

    private Component tagName(ItemStack item) {
        List<TagKey<Item>> tags = ConditionMenu.tags(item.getItem());
        int index = menu.tagIndex();
        return item.isEmpty() || index < 0 || index >= tags.size()
                ? Component.translatable(DisplayContent.NOTHING_KEY)
                : Component.literal("#" + tags.get(index).location());
    }
}
