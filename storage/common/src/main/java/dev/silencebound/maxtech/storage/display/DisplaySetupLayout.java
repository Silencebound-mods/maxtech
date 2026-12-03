package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import java.util.ArrayList;
import java.util.List;

/**
 * Where the settings screen's widgets sit, in panel coordinates: the settings with only the controls a source and style
 * use (source, presets, mode, colour, window and interval are dropdowns). The client screen builds its widgets from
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

    public static final Box SOURCE = new Box("source", 8, ROW_SOURCE, 84, BUTTON_HEIGHT);
    public static final Box PRESETS = new Box("presets", 94, ROW_SOURCE, 56, BUTTON_HEIGHT);
    /** The template editor's button on a display with a preset, right of the presets. */
    public static final Box EDIT_AS_TEXT = new Box("edit as text", 152, ROW_SOURCE, 16, BUTTON_HEIGHT);
    public static final Box MODE = new Box("mode", 8, ROW_MODE, 100, BUTTON_HEIGHT);
    public static final Box ACCENT = new Box("colour", 112, ROW_MODE, 56, BUTTON_HEIGHT);
    public static final Box TAG = new Box("next tag", 128, DisplayMenu.SLOT_Y, 40, BUTTON_HEIGHT);
    public static final Box WINDOW = new Box("window", 8, ROW_WINDOW, 80, BUTTON_HEIGHT);
    public static final Box WINDOW_BELOW = new Box("window", 8, ROW_EXTRA, 80, BUTTON_HEIGHT);
    public static final Box INTERVAL = new Box("interval", 92, ROW_WINDOW, 76, BUTTON_HEIGHT);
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

    /** A custom display's settings: its template editor in the source's place. */
    public static final Box EDIT_TEMPLATE = new Box("edit template", 8, ROW_SOURCE, 84, BUTTON_HEIGHT);
    /** A custom display's way back to its preset, in the style's place. */
    public static final Box BACK_TO_PRESET = new Box("back to preset", 8, ROW_MODE, 100, BUTTON_HEIGHT);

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
        List<Box> out = new ArrayList<>(List.of(SOURCE, PRESETS, EDIT_AS_TEXT, ACCENT));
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
