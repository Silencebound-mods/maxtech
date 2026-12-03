package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import java.util.Optional;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.storage.controller.alarm.AlarmTexts;
import dev.silencebound.maxtech.storage.devicetab.client.DeviceScreen;
import dev.silencebound.maxtech.storage.display.DisplayChartSave;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayControls;
import dev.silencebound.maxtech.storage.display.DisplayMenu;
import dev.silencebound.maxtech.storage.display.DisplayPreset;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySetupLayout;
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
import dev.silencebound.maxtech.storage.display.template.TemplateTexts;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.storage.history.ChartValue;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.machine.client.MenuClick;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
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

    /** GUI pixels per block of the preview's face, so a 160 px preview is a two block wide screen. */
    private static final float PREVIEW_SCALE = 80F;

    private View view = View.SETTINGS;
    private boolean viewChosen;
    private int builtKey = -1;
    /** The picker's group labels with their y, filled with its buttons. */
    private final List<Component> pickerLabels = new ArrayList<>();
    private final List<Integer> pickerLabelY = new ArrayList<>();
    private @Nullable AccentButton nextTag;
    private @Nullable EditBox chartValue;
    /** The chart value last sent or loaded, so closing the screen sends only a change. */
    private String sentChartValue = "";
    private boolean chartValueBad;
    private @Nullable EditBox targetBox;
    /** The target last sent or loaded, as typed. */
    private String sentTarget = "";
    private boolean targetBad;
    /** Until when a click on "Back to preset" confirms it (game time). */
    private long confirmUntil = Long.MIN_VALUE;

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
        pickerLabels.clear();
        pickerLabelY.clear();
        nextTag = null;
        chartValue = null;
        targetBox = null;
        // Only the widgets of the current view, and in the settings view only those the source and style use, exist:
        // controls that share a place are never there together.
        switch (view) {
            case SETTINGS -> initSettings();
            case PRESETS -> initPresets();
            case SOURCES -> initPicker();
        }
        builtKey = layoutKey();
    }

    /** What the widgets were built for; when it changes the screen builds them again. */
    private int layoutKey() {
        return switch (view) {
            case PRESETS -> 1;
            case SOURCES -> 2;
            case SETTINGS -> (custom() ? 4096 : 3) + menu.source().id() * 32 + menu.mode().id();
        };
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (layoutKey() != builtKey) {
            sendChartValue();
            sendTarget();
            rebuildWidgets();
        }
    }

    private void initSettings() {
        if (custom()) {
            initCustom();
            return;
        }
        DisplaySettings settings = current();
        DisplaySourceKind source = settings.source();
        boolean chart = DisplayControls.isChart(settings);
        boolean target = DisplayControls.usesTarget(settings);
        button(DisplaySetupLayout.SOURCE, () -> setView(View.SOURCES), () -> Component
                .translatable(DisplayContent.SOURCE_KEY, Component.translatable(menu.source().translationKey())));
        button(DisplaySetupLayout.PRESETS, () -> setView(View.PRESETS),
                () -> Component.translatable(DisplayContent.PRESETS_KEY));
        if (DisplayControls.hasModes(source)) {
            add(DisplaySetupLayout.MODE, DisplayMenu.CYCLE_MODE,
                    () -> Component.translatable(menu.mode().translationKey()));
        }
        add(DisplaySetupLayout.ACCENT, DisplayMenu.CYCLE_ACCENT,
                () -> Component.translatable(DisplayContent.ACCENT_KEY));
        if (source == DisplaySourceKind.TAG_COUNT) {
            nextTag = add(DisplaySetupLayout.TAG, DisplayMenu.NEXT_TAG, () -> Component.literal(">"));
        }
        if (chart || DisplayControls.usesWindow(settings)) {
            // The time-left face has the target box in the window's place, so its window goes below.
            add(target ? DisplaySetupLayout.WINDOW_BELOW : DisplaySetupLayout.WINDOW, DisplayMenu.CYCLE_WINDOW,
                    () -> chart
                            ? Component.translatable(DisplayContent.CHART_WINDOW_KEY, menu.chartHours())
                            : Component.translatable(DisplayContent.WINDOW_KEY, menu.windowSeconds()));
        }
        switch (DisplayControls.editor(source)) {
            case TEXT ->
                edit(Component.translatable(DisplayContent.EDIT_TEXT_KEY), () -> new DisplayTextScreen(menu, this));
            case TASKS -> edit(Component.translatable(TaskTexts.EDIT_TASKS), () -> new TaskBoardScreen(menu, this));
            case LIST -> edit(Component.translatable(MaterialTexts.EDIT), () -> new MaterialListScreen(menu, this));
            case NONE -> {
            }
        }
        if (chart) {
            add(DisplaySetupLayout.INTERVAL, DisplayMenu.CYCLE_INTERVAL, () -> Component
                    .translatable(DisplayContent.CHART_INTERVAL_KEY, intervalText(menu.chartInterval())));
            EditBox box = editBox(DisplaySetupLayout.CHART_VALUE);
            box.setMaxLength(ChartValue.MAX_LENGTH);
            box.setHint(Component.translatable(DisplayContent.CHART_VALUE_HINT_KEY));
            box.setTooltip(Tooltip.create(Component.translatable(DisplayContent.CHART_VALUE_TIP_KEY)));
            if (minecraft != null && minecraft.level != null) {
                sentChartValue = menu.clientSettings(minecraft.level).chart().value();
            }
            box.setValue(sentChartValue);
            box.setResponder(text -> chartValueBad = !text.isBlank() && ChartValue.parse(text).isEmpty());
            chartValue = addRenderableWidget(box);
        }
        if (DisplayControls.usesLight(settings)) {
            add(DisplaySetupLayout.light(settings), DisplayMenu.CYCLE_LIGHT, () -> Component.translatable(
                    StyleTexts.LIGHT, menu.lightWarn(), menu.lightBad(),
                    Component.translatable(menu.lightLowBad() ? StyleTexts.LIGHT_EMPTYING : StyleTexts.LIGHT_FILLING)));
        }
        if (DisplayControls.usesIconPin(settings)) {
            AccentButton pin = add(DisplaySetupLayout.icon(settings), DisplayMenu.TOGGLE_ICON_PIN, () -> Component
                    .translatable(menu.iconPinned() ? DisplayContent.ICON_PINNED_KEY : DisplayContent.ICON_CYCLE_KEY));
            pin.setTooltip(Tooltip.create(Component.translatable(DisplayContent.ICON_TIP_KEY)));
        }
        if (target) {
            EditBox box = editBox(DisplaySetupLayout.TARGET);
            box.setMaxLength(DisplayTargetSave.MAX_LENGTH);
            box.setHint(Component.translatable(StyleTexts.TARGET_HINT));
            box.setTooltip(Tooltip.create(Component.translatable(StyleTexts.TARGET_TIP)));
            if (minecraft != null && minecraft.level != null) {
                long amount = menu.clientSettings(minecraft.level).style().target();
                sentTarget = amount == 0 ? "" : Long.toString(amount);
            }
            box.setValue(sentTarget);
            box.setResponder(text -> targetBad = DisplayStyles.parseAmount(text) < 0);
            targetBox = addRenderableWidget(box);
        }
    }

    /** Whether the display shows a custom template, as the client's copy of its settings says. */
    private boolean custom() {
        return minecraft != null && minecraft.level != null && menu.clientSettings(minecraft.level).custom();
    }

    /**
     * A custom display's settings: its template editor, the presets, the way back to the preset underneath (a second
     * click within three seconds confirms) and the colour.
     */
    private void initCustom() {
        button(DisplaySetupLayout.EDIT_TEMPLATE, () -> {
            if (minecraft != null && minecraft.level != null) {
                minecraft.setScreen(
                        new DisplayTemplateScreen(menu, this, menu.clientSettings(minecraft.level).template()));
            }
        }, () -> Component.translatable(TemplateTexts.EDIT));
        button(DisplaySetupLayout.PRESETS, () -> setView(View.PRESETS),
                () -> Component.translatable(DisplayContent.PRESETS_KEY));
        AccentButton back = button(DisplaySetupLayout.BACK_TO_PRESET, () -> {
            long now = minecraft == null || minecraft.level == null ? 0 : minecraft.level.getGameTime();
            if (now < confirmUntil) {
                confirmUntil = Long.MIN_VALUE;
                MenuClick.send(menu, DisplayMenu.BACK_TO_PRESET);
            } else {
                confirmUntil = now + 60;
            }
        }, () -> Component.translatable(confirming() ? TemplateTexts.CONFIRM : TemplateTexts.BACK_TO_PRESET));
        back.setTooltip(Tooltip.create(Component.translatable(TemplateTexts.BACK_TIP)));
        add(DisplaySetupLayout.ACCENT, DisplayMenu.CYCLE_ACCENT,
                () -> Component.translatable(DisplayContent.ACCENT_KEY));
    }

    private boolean confirming() {
        return minecraft != null && minecraft.level != null && minecraft.level.getGameTime() < confirmUntil;
    }

    /** The template editor, filled with the custom template or one showing what the settings show now. */
    private void editAsText() {
        if (minecraft == null) {
            return;
        }
        DisplaySettings settings = current();
        if (settings.custom()) {
            minecraft.setScreen(new DisplayTemplateScreen(menu, this, settings.template()));
            return;
        }
        String template = Templates.of(settings, Component.translatable(settings.source().translationKey()).getString(),
                new Templates.Words() {
                    @Override
                    public String text(String key) {
                        return Component.translatable(key).getString();
                    }

                    @Override
                    public String item(String id) {
                        Item item = Templates.item(id);
                        return item == null ? id : Component.translatable(item.getDescriptionId()).getString();
                    }
                });
        minecraft.setScreen(new DisplayTemplateScreen(menu, this, template));
    }

    /** The ten presets, two columns, and a way past them to the settings or the template editor. */
    private void initPresets() {
        DisplayPreset[] presets = DisplayPreset.values();
        for (int i = 0; i < presets.length; i++) {
            DisplayPreset preset = presets[i];
            int id = DisplayMenu.PRESET_BASE + i;
            Box box = DisplaySetupLayout.preset(i);
            AccentButton button = new AccentButton(leftPos + box.x(), topPos + box.y(), box.width(), box.height(),
                    Component.translatable(preset.translationKey()), () -> {
                        MenuClick.send(menu, id);
                        setView(View.SETTINGS);
                    });
            button.setTooltip(Tooltip.create(Component.translatable(DisplayContent.PRESET_TIP_KEY,
                    Component.translatable(preset.source().translationKey()),
                    Component.translatable(preset.mode().translationKey()))));
            addRenderableWidget(button);
        }
        Box other = DisplaySetupLayout.other();
        addRenderableWidget(new AccentButton(leftPos + other.x(), topPos + other.y(), other.width(), other.height(),
                Component.translatable(DisplayContent.OTHER_KEY), () -> setView(View.SETTINGS)));
        Box asText = DisplaySetupLayout.asText();
        AccentButton text = new AccentButton(leftPos + asText.x(), topPos + asText.y(), asText.width(), asText.height(),
                Component.translatable(TemplateTexts.TITLE), this::editAsText);
        text.setTooltip(Tooltip.create(Component.translatable(TemplateTexts.EDIT_AS_TEXT_TIP)));
        addRenderableWidget(text);
    }

    /** The grouped source picker: one click picks a source and goes back to the settings. */
    private void initPicker() {
        for (DisplaySetupLayout.Label label : DisplaySetupLayout.pickerLabels()) {
            pickerLabels.add(Component.translatable(label.group().translationKey()));
            pickerLabelY.add(label.y());
        }
        for (DisplaySetupLayout.Cell cell : DisplaySetupLayout.pickerCells()) {
            DisplaySourceKind source = cell.source();
            int id = DisplayMenu.SOURCE_BASE + source.id();
            Box box = cell.box();
            AccentButton button = new AccentButton(leftPos + box.x(), topPos + box.y(), box.width(), box.height(),
                    Component.translatable(source.translationKey()), () -> {
                        MenuClick.send(menu, id);
                        setView(View.SETTINGS);
                    });
            BooleanSupplier current = () -> menu.source() == source;
            addRenderableWidget(button.lit(current));
        }
        Box back = DisplaySetupLayout.back();
        addRenderableWidget(new AccentButton(leftPos + back.x(), topPos + back.y(), back.width(), back.height(),
                Component.translatable(DisplayContent.BACK_KEY), () -> setView(View.SETTINGS)));
    }

    private void setView(View next) {
        view = next;
        menu.setSlotHidden(next != View.SETTINGS || custom());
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
                box.keyPressed(event.key(), event.scancode(), event.modifiers());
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

    private AccentButton add(Box box, int id, Supplier<Component> label) {
        return addRenderableWidget(
                MenuClick.button(leftPos + box.x(), topPos + box.y(), box.width(), box.height(), label, menu, id));
    }

    private EditBox editBox(Box box) {
        return new EditBox(font, leftPos + box.x(), topPos + box.y(), box.width(), box.height(), Component.empty());
    }

    /** A button that only changes this screen. */
    private AccentButton button(Box box, Runnable action, Supplier<Component> label) {
        return addRenderableWidget(
                new AccentButton(leftPos + box.x(), topPos + box.y(), box.width(), box.height(), label.get(), action)
                        .label(label));
    }

    /** A button that opens an editor over the still open menu: the text editor, the task board or the list. */
    private AccentButton edit(Component label, Supplier<Screen> editor) {
        return addRenderableWidget(
                new AccentButton(leftPos + DisplaySetupLayout.EDIT.x(), topPos + DisplaySetupLayout.EDIT.y(),
                        DisplaySetupLayout.EDIT.width(), DisplaySetupLayout.EDIT.height(), label, () -> {
                            if (minecraft != null) {
                                minecraft.setScreen(editor.get());
                            }
                        }));
    }

    /** Colours the typed boxes and hides the slots in the views without them. */
    private void arrange() {
        EditBox box = chartValue;
        if (box != null) {
            box.setTextColor(chartValueBad ? Accent.palette().red() : AccentFrame.text());
        }
        EditBox targetEdit = targetBox;
        if (targetEdit != null) {
            targetEdit.setTextColor(targetBad ? Accent.palette().red() : AccentFrame.text());
        }
        menu.setSlotHidden(view != View.SETTINGS || custom());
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
            // The ghost slot holds items only: another kind's counted key is drawn over it.
            Optional<StoredKey<?>> counted = current().item();
            if (!custom() && counted.isPresent() && !(counted.get().key() instanceof ItemKey)) {
                KeyDisplay.draw(graphics, counted.get(), leftPos + DisplayMenu.SLOT_X, topPos + DisplayMenu.SLOT_Y);
            }
            extractPreview(graphics);
            // The accent swatch inside the colour button.
            int colour = 0xFF000000
                    | DisplaySettings.ACCENTS.getInt(Math.clamp(menu.accent(), 0, DisplaySettings.ACCENTS.size() - 1));
            graphics.fill(leftPos + 158, topPos + DisplaySetupLayout.ROW_MODE + 4, leftPos + 166,
                    topPos + DisplaySetupLayout.ROW_MODE + 12, colour);
        }
    }

    /**
     * The face as it looks in the world, from the settings now and the latest values the client has: the painter of the
     * world's faces drawn into a picture-in-picture. Before the display's first update there is no data to draw.
     */
    private void extractPreview(GuiGraphicsExtractor graphics) {
        int x = leftPos + 8;
        int y = topPos + DisplaySetupLayout.PREVIEW_Y;
        graphics.fill(x, y, x + DisplaySetupLayout.PREVIEW_W, y + DisplaySetupLayout.PREVIEW_H, AccentFrame.slotEdge());
        graphics.fill(x + 1, y + 1, x + DisplaySetupLayout.PREVIEW_W - 1, y + DisplaySetupLayout.PREVIEW_H - 1,
                0xFF0A1418);
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        DisplayView shown = menu.clientView(minecraft.level);
        DisplaySettings settings = current();
        if (shown == null || shown.status() == DisplayUpdate.NO_DATA) {
            AccentFrame.text(graphics, font, Component.translatable(DisplayContent.NO_PREVIEW_KEY), x + 4,
                    y + DisplaySetupLayout.PREVIEW_H / 2 - 4, DisplaySetupLayout.PREVIEW_W - 8, AccentFrame.label(), -1,
                    -1);
            return;
        }
        long gameTime = minecraft.level.getGameTime();
        if (settings.source() != DisplaySourceKind.HISTORY) {
            // The world's renderer samples only while it draws this screen; the preview keeps the window going too.
            shown.sample(gameTime, Math.max(1, settings.windowSeconds() * 20 / DisplayView.SAMPLES));
        }
        graphics.submitPictureInPictureRenderState(
                new DisplayPreviewState(settings, shown, gameTime, x + 1, y + 1, x + DisplaySetupLayout.PREVIEW_W - 1,
                        y + DisplaySetupLayout.PREVIEW_H - 1, PREVIEW_SCALE, graphics.peekScissorStack()));
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        switch (view) {
            case PRESETS -> AccentFrame.text(graphics, font, Component.translatable(DisplayContent.PRESETS_TITLE_KEY),
                    8, DisplaySetupLayout.PREVIEW_Y + 4, imageWidth - 16, AccentFrame.text(), xm, ym);
            case SOURCES -> {
                for (int i = 0; i < pickerLabels.size(); i++) {
                    AccentFrame.text(graphics, font, pickerLabels.get(i), 8, pickerLabelY.get(i), imageWidth - 16,
                            AccentFrame.label(), xm, ym);
                }
                return;
            }
            case SETTINGS -> settingsLabels(graphics, xm, ym);
        }
    }

    private void settingsLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        if (custom()) {
            AccentFrame.text(graphics, font, Component.translatable(TemplateTexts.CUSTOM_HINT), 8,
                    DisplayMenu.SLOT_Y + 4, imageWidth - 16, AccentFrame.label(), xm, ym);
            return;
        }
        DisplaySettings settings = current();
        if (DisplayControls.isChart(settings)) {
            EditBox box = chartValue;
            if (chartValueBad && box != null) {
                AccentFrame.text(graphics, font,
                        Component.translatable(DisplayContent.CHART_BAD_VALUE_KEY, box.getValue()), 8,
                        DisplaySetupLayout.ROW_WINDOW + 20, imageWidth - 16, Accent.palette().red(), xm, ym);
            }
        } else {
            AccentButton button = nextTag;
            int right = button != null && button.visible ? button.getX() - leftPos - 4 : imageWidth - 8;
            int left = DisplayControls.usesItem(settings.source()) ? 30 : 8;
            AccentFrame.text(graphics, font, subject(), left, DisplayMenu.SLOT_Y + 4, right - left, AccentFrame.label(),
                    xm, ym);
        }
        if (!DisplayControls.usesTarget(settings) && !DisplayControls.isChart(settings)
                && DisplayControls.hasModes(settings.source()) && menu.graphsLocked()) {
            AccentFrame.text(graphics, font, Component.translatable(DisplayContent.GRAPHS_LOCKED_KEY), 8,
                    DisplaySetupLayout.ROW_EXTRA + 4, imageWidth - 16, AccentFrame.label(), xm, ym);
        }
    }

    /** What the screen counts: the item, or the tag picked from the item's tags; a hint for the other sources. */
    private Component subject() {
        ItemStack item = menu.countedItem();
        return switch (menu.source()) {
            case ITEM_COUNT -> counted(item);
            case TAG_COUNT -> tagName();
            case LOGIC_NOTICES -> Component.translatable(DisplayContent.NOTICES_HINT_KEY);
            case TEXT -> Component.translatable(DisplayContent.TEXT_HINT_KEY);
            case TASK_BOARD -> Component.translatable(TaskTexts.HINT);
            case ALARMS -> Component.translatable(AlarmTexts.HINT);
            case MATERIAL_LIST -> Component.translatable(MaterialTexts.HINT);
            case PRODUCTION -> Component.translatable(ProductionTexts.HINT);
            case CRAFTING_STATUS -> Component.translatable(CraftingTexts.HINT);
            case CRAFTING_CPUS -> Component.translatable(CraftingTexts.CPU_HINT);
            case CRAFTING_BLOCKERS,
                    CRAFTING_STEPS ->
                item.isEmpty()
                        ? Component.translatable(menu.source() == DisplaySourceKind.CRAFTING_BLOCKERS
                                ? CraftingTexts.BLOCKERS_HINT
                                : CraftingTexts.STEPS_HINT)
                        : item.getHoverName();
            default -> Component.empty();
        };
    }

    /** The counted key's name: the ghost slot's item, or a key of another kind from the settings. */
    private Component counted(ItemStack item) {
        if (!item.isEmpty()) {
            return item.getHoverName();
        }
        Optional<StoredKey<?>> key = current().item();
        return key.isEmpty() || key.get().key() instanceof ItemKey
                ? Component.translatable(DisplayContent.NOTHING_KEY)
                : KeyDisplay.name(key.get());
    }

    private Component tagName() {
        ItemStack item = menu.countedItem();
        Optional<StoredKey<?>> key = item.isEmpty() ? current().item() : Optional.of(StorageKeys.of(ItemKey.of(item)));
        List<TagKey<Item>> tags = key.isEmpty() ? List.of() : DisplayMenu.tags(key.get());
        int index = menu.tagIndex();
        return index < 0 || index >= tags.size()
                ? Component.translatable(DisplayContent.NOTHING_KEY)
                : Component.literal("#" + tags.get(index).location());
    }
}
