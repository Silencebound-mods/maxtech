package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import org.jspecify.annotations.Nullable;

/**
 * The presets the settings screen offers on a display that was never set up: one click sets the source, the style and
 * the window together. A preset leaves the counted item, the colour, the text, the board and the target alone, so
 * picking one on a configured display only changes how it shows. The menu applies them by button id
 * ({@link DisplayMenu#PRESET_BASE} plus the index), never from client data.
 */
public enum DisplayPreset {
    /** One item's count as a big number with a trend arrow over two minutes. */
    ITEM_COUNTER("item_counter", DisplaySourceKind.ITEM_COUNT, DisplayMode.BIG, 120),
    /** The cells' bytes as one bar split into items, fluids and other. */
    STORAGE_USAGE("storage_usage", DisplaySourceKind.STORAGE_KINDS, DisplayMode.STACK, 60),
    /** Stored power on a gauge. */
    POWER("power", DisplaySourceKind.POWER_STORED, DisplayMode.GAUGE, 60),
    /** The display's own text. */
    TEXT_SIGN("text_sign", DisplaySourceKind.TEXT, DisplayMode.VALUE, 60),
    /** A task board. */
    TASK_BOARD("task_board", DisplaySourceKind.TASK_BOARD, DisplayMode.VALUE, 60),
    /** The controller's alarms. */
    ALARMS("alarms", DisplaySourceKind.ALARMS, DisplayMode.VALUE, 60),
    /** Items per minute of the network's producers. */
    PRODUCTION("production", DisplaySourceKind.PRODUCTION, DisplayMode.VALUE, 60),
    /** The unfinished crafting jobs. */
    CRAFTING_STATUS("crafting_status", DisplaySourceKind.CRAFTING_STATUS, DisplayMode.VALUE, 60),
    /** The items stored most, as icons with counts. */
    TOP_ITEMS("top_items", DisplaySourceKind.TOP_ITEMS, DisplayMode.GRID, 60),
    /** One item's count against a target (typed in the settings), as a progress bar. */
    STOCK_TARGET("stock_target", DisplaySourceKind.ITEM_COUNT, DisplayMode.PROGRESS, 60);

    private static final DisplayPreset[] VALUES = values();

    private final String name;
    private final DisplaySourceKind source;
    private final DisplayMode mode;
    private final int windowSeconds;

    DisplayPreset(String name, DisplaySourceKind source, DisplayMode mode, int windowSeconds) {
        this.name = name;
        this.source = source;
        this.mode = mode;
        this.windowSeconds = windowSeconds;
    }

    /** The preset at {@code index} in declaration order, or null when out of range. */
    public static @Nullable DisplayPreset byIndex(int index) {
        return index >= 0 && index < VALUES.length ? VALUES[index] : null;
    }

    public DisplaySourceKind source() {
        return source;
    }

    public DisplayMode mode() {
        return mode;
    }

    public int windowSeconds() {
        return windowSeconds;
    }

    /** {@code settings} with this preset's source, style and window. */
    public DisplaySettings apply(DisplaySettings settings) {
        return settings.withSource(source).withMode(mode).withWindow(windowSeconds);
    }

    public String translationKey() {
        return "gui." + MaxtechStorage.MOD_ID + ".display.preset." + name;
    }
}
