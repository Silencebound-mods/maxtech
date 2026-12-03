package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import java.util.ArrayList;
import java.util.List;

/**
 * Where the settings screen's widgets sit, in panel coordinates, for each of its views: the preset grid, the source
 * picker and the settings with only the controls a source and style use. The client screen builds its widgets from
 * these rectangles and a test runs Lib's {@code LayoutCheck} over every view and source, so a control that shares a
 * place with another one is caught without a client. Pure logic.
 */
public final class DisplaySetupLayout {
    public static final int PREVIEW_Y = 8;
    public static final int PREVIEW_W = 160;
    public static final int PREVIEW_H = 36;
    public static final int BUTTON_HEIGHT = 16;
    public static final int ROW_SOURCE = 47;
    public static final int ROW_MODE = 65;
    /** The row of the window, the editors, the target and the chart's interval. */
    public static final int ROW_WINDOW = 101;
    /** The row below it: the status light, and the time-left face's window. */
    public static final int ROW_EXTRA = 119;
    public static final int PRESET_TOP = 26;
    public static final int PRESET_STEP = 20;
    public static final int PICKER_BUTTON = 14;
    public static final int PICKER_LABEL = 9;
    /** The room between two rows of picker buttons: Lib's layout check minimum. */
    public static final int PICKER_GAP = LayoutCheck.MIN_GAP;

    public static final Box SOURCE = new Box("source", 8, ROW_SOURCE, 108, BUTTON_HEIGHT);
    public static final Box PRESETS = new Box("presets", 120, ROW_SOURCE, 48, BUTTON_HEIGHT);
    public static final Box MODE = new Box("mode", 8, ROW_MODE, 100, BUTTON_HEIGHT);
    public static final Box ACCENT = new Box("colour", 112, ROW_MODE, 56, BUTTON_HEIGHT);
    public static final Box TAG = new Box("next tag", 128, DisplayMenu.SLOT_Y, 40, BUTTON_HEIGHT);
    public static final Box WINDOW = new Box("window", 8, ROW_WINDOW, 100, BUTTON_HEIGHT);
    public static final Box WINDOW_BELOW = new Box("window", 8, ROW_EXTRA, 100, BUTTON_HEIGHT);
    public static final Box INTERVAL = new Box("interval", 112, ROW_WINDOW, 56, BUTTON_HEIGHT);
    public static final Box EDIT = new Box("edit", 8, ROW_WINDOW, 160, BUTTON_HEIGHT);
    public static final Box TARGET = new Box("target", 9, ROW_WINDOW + 1, 158, 14);
    public static final Box CHART_VALUE = new Box("chart value", 9, DisplayMenu.SLOT_Y + 1, 158, 14);
    public static final Box LIGHT = new Box("light", 8, ROW_EXTRA, 160, BUTTON_HEIGHT);
    /** The light's box when the tag count's icon button shares its row. */
    public static final Box LIGHT_NARROW = new Box("light", 8, ROW_EXTRA, 100, BUTTON_HEIGHT);
    /** A tag count's icon button: right of the window, or in the row below when a target box has the window's row. */
    public static final Box ICON = new Box("icon", 112, ROW_WINDOW, 56, BUTTON_HEIGHT);
    public static final Box ICON_BELOW = new Box("icon", 112, ROW_EXTRA, 56, BUTTON_HEIGHT);

    /** One source button of the picker. */
    public record Cell(DisplaySourceKind source, Box box) {
    }

    /** A group's label line in the picker. */
    public record Label(DisplayControls.Group group, int y) {
    }

    private DisplaySetupLayout() {
    }

    /** The preset grid's button for the preset at {@code index}: two columns. */
    public static Box preset(int index) {
        return new Box("preset " + index, 8 + index % 2 * 82, PRESET_TOP + index / 2 * PRESET_STEP, 78, BUTTON_HEIGHT);
    }

    /** The grid's button past the presets, to the settings. */
    public static Box other() {
        return new Box("other settings", 8, PRESET_TOP + (DisplayPreset.values().length + 1) / 2 * PRESET_STEP + 4, 78,
                BUTTON_HEIGHT);
    }

    /** The grid's "Edit as text" button, beside {@link #other()}: the template editor from the settings now. */
    public static Box asText() {
        Box other = other();
        return new Box("edit as text", 90, other.y(), 78, BUTTON_HEIGHT);
    }

    /** A custom display's settings: its template editor in the source's place. */
    public static final Box EDIT_TEMPLATE = new Box("edit template", 8, ROW_SOURCE, 108, BUTTON_HEIGHT);
    /** A custom display's way back to its preset, in the style's place. */
    public static final Box BACK_TO_PRESET = new Box("back to preset", 8, ROW_MODE, 100, BUTTON_HEIGHT);

    /** The preset grid's buttons. */
    public static List<Box> presets() {
        List<Box> out = new ArrayList<>();
        for (int i = 0; i < DisplayPreset.values().length; i++) {
            out.add(preset(i));
        }
        out.add(other());
        out.add(asText());
        return out;
    }

    /** The picker's source buttons, three to a row under their group's label. */
    public static List<Cell> pickerCells() {
        List<Cell> out = new ArrayList<>();
        int y = PREVIEW_Y;
        for (DisplayControls.Group group : DisplayControls.Group.values()) {
            y += PICKER_LABEL;
            List<DisplaySourceKind> sources = group.sources();
            for (int i = 0; i < sources.size(); i++) {
                DisplaySourceKind source = sources.get(i);
                out.add(new Cell(source, new Box(source.getSerializedName(), 8 + i % 3 * 54,
                        y + i / 3 * (PICKER_BUTTON + PICKER_GAP), 52, PICKER_BUTTON)));
            }
            y += (sources.size() + 2) / 3 * (PICKER_BUTTON + PICKER_GAP) + 2;
        }
        return out;
    }

    /** The picker's group labels, each above its buttons. */
    public static List<Label> pickerLabels() {
        List<Label> out = new ArrayList<>();
        int y = PREVIEW_Y;
        for (DisplayControls.Group group : DisplayControls.Group.values()) {
            out.add(new Label(group, y));
            y += PICKER_LABEL + (group.sources().size() + 2) / 3 * (PICKER_BUTTON + PICKER_GAP) + 2;
        }
        return out;
    }

    /** The picker's way back, under the last group. */
    public static Box back() {
        int y = PREVIEW_Y;
        for (DisplayControls.Group group : DisplayControls.Group.values()) {
            y += PICKER_LABEL + (group.sources().size() + 2) / 3 * (PICKER_BUTTON + PICKER_GAP) + 2;
        }
        return new Box("back", 8, y, 160, PICKER_BUTTON);
    }

    /** The picker's widgets. */
    public static List<Box> picker() {
        List<Box> out = new ArrayList<>();
        for (Cell cell : pickerCells()) {
            out.add(cell.box());
        }
        out.add(back());
        return out;
    }

    /** The tag count's icon button for {@code settings}. */
    public static Box icon(DisplaySettings settings) {
        return DisplayControls.usesTarget(settings) ? ICON_BELOW : ICON;
    }

    /** The status light's button for {@code settings}. */
    public static Box light(DisplaySettings settings) {
        return DisplayControls.usesIconPin(settings) ? LIGHT_NARROW : LIGHT;
    }

    /** The settings view's widgets for {@code settings}: only the controls its source and style use. */
    public static List<Box> settings(DisplaySettings settings) {
        DisplaySourceKind source = settings.source();
        boolean chart = DisplayControls.isChart(settings);
        boolean target = DisplayControls.usesTarget(settings);
        if (settings.custom()) {
            return List.of(EDIT_TEMPLATE, PRESETS, BACK_TO_PRESET, ACCENT);
        }
        List<Box> out = new ArrayList<>(List.of(SOURCE, PRESETS, ACCENT));
        if (DisplayControls.hasModes(source)) {
            out.add(MODE);
        }
        if (source == DisplaySourceKind.TAG_COUNT) {
            out.add(TAG);
        }
        if (chart || DisplayControls.usesWindow(settings)) {
            out.add(target ? WINDOW_BELOW : WINDOW);
        }
        if (DisplayControls.editor(source) != DisplayControls.Editor.NONE) {
            out.add(EDIT);
        }
        if (chart) {
            out.add(INTERVAL);
            out.add(CHART_VALUE);
        }
        if (DisplayControls.usesLight(settings)) {
            out.add(light(settings));
        }
        if (DisplayControls.usesIconPin(settings)) {
            out.add(icon(settings));
        }
        if (target) {
            out.add(TARGET);
        }
        return out;
    }
}
