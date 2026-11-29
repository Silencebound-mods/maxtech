package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;

/** Lang keys and English of the styled faces ({@link DisplayMode#styled()}) and their settings. */
public final class StyleTexts {
    private static final String KEY = "gui." + MaxtechStorage.MOD_ID + ".display.style.";

    /** The target box's hint and tooltip. */
    public static final String TARGET_HINT = KEY + "target_hint";
    public static final String TARGET_TIP = KEY + "target_tip";
    /** The light's button: amber percent, red percent, direction. */
    public static final String LIGHT = KEY + "light";
    public static final String LIGHT_FILLING = KEY + "light_filling";
    public static final String LIGHT_EMPTYING = KEY + "light_emptying";
    /** On the face: "value / target", a percentage, and a change over the window. */
    public static final String PROGRESS = KEY + "progress";
    public static final String PERCENT = KEY + "percent";
    public static final String TREND = KEY + "trend";

    /** The ETA face: "Full in 3 h", "Empty in 20 min", and the states without a time. */
    public static final String ETA_FULL = KEY + "eta_full";
    public static final String ETA_EMPTY = KEY + "eta_empty";
    public static final String ETA_STEADY = KEY + "eta_steady";
    public static final String ETA_AT_FULL = KEY + "eta_at_full";
    public static final String ETA_AT_EMPTY = KEY + "eta_at_empty";
    public static final String ETA_MEASURING = KEY + "eta_measuring";
    private static final String[] UNITS = {KEY + "unit_s", KEY + "unit_min", KEY + "unit_h", KEY + "unit_d"};
    /** The stacked bar's legend, and its text without cells. */
    public static final String STACK_ITEMS = KEY + "stack_items";
    public static final String STACK_FLUIDS = KEY + "stack_fluids";
    public static final String STACK_OTHER = KEY + "stack_other";
    public static final String NO_CELLS = KEY + "no_cells";
    /** The item grid and table: no items, a rate per minute. */
    public static final String TOP_EMPTY = KEY + "top_empty";
    public static final String RATE = KEY + "rate";
    /** The hourly bars' axis: hours back, and the newest bar. */
    public static final String HIST_AGO = KEY + "hist_ago";
    public static final String HIST_NOW = KEY + "hist_now";
    /** The ticker's line when the source has nothing to say. */
    public static final String TICKER_EMPTY = KEY + "ticker_empty";

    private StyleTexts() {
    }

    /** The lang key of a duration in {@code unit} ({@link DisplayStyles#unit}). */
    public static String unit(int unit) {
        return UNITS[unit];
    }

    static void init() {
        ModContent.CONTENT.translation(TARGET_HINT, "Target (blank: the source's maximum)");
        ModContent.CONTENT.translation(TARGET_TIP,
                "The amount that counts as full, for progress, light, gauge and ring. Write 2000, 2,000 or 1.5k.");
        ModContent.CONTENT.translation(LIGHT, "Amber at %s%%, red at %s%% (%s)");
        ModContent.CONTENT.translation(LIGHT_FILLING, "filling up");
        ModContent.CONTENT.translation(LIGHT_EMPTYING, "running low");
        ModContent.CONTENT.translation(PROGRESS, "%s / %s");
        ModContent.CONTENT.translation(PERCENT, "%s%%");
        ModContent.CONTENT.translation(TREND, "%s in %s s");
        ModContent.CONTENT.translation(ETA_FULL, "Full in %s");
        ModContent.CONTENT.translation(ETA_EMPTY, "Empty in %s");
        ModContent.CONTENT.translation(ETA_STEADY, "Steady");
        ModContent.CONTENT.translation(ETA_AT_FULL, "Full");
        ModContent.CONTENT.translation(ETA_AT_EMPTY, "Empty");
        ModContent.CONTENT.translation(ETA_MEASURING, "Measuring...");
        ModContent.CONTENT.translation(UNITS[DisplayStyles.SECONDS], "%s s");
        ModContent.CONTENT.translation(UNITS[DisplayStyles.MINUTES], "%s min");
        ModContent.CONTENT.translation(UNITS[DisplayStyles.HOURS], "%s h");
        ModContent.CONTENT.translation(UNITS[DisplayStyles.DAYS], "%s d");
        ModContent.CONTENT.translation(STACK_ITEMS, "Items %s");
        ModContent.CONTENT.translation(STACK_FLUIDS, "Fluids %s");
        ModContent.CONTENT.translation(STACK_OTHER, "Other %s");
        ModContent.CONTENT.translation(NO_CELLS, "No storage cells");
        ModContent.CONTENT.translation(TOP_EMPTY, "No items stored");
        ModContent.CONTENT.translation(RATE, "%s/min");
        ModContent.CONTENT.translation(HIST_AGO, "%s h ago");
        ModContent.CONTENT.translation(HIST_NOW, "now");
        ModContent.CONTENT.translation(TICKER_EMPTY, "Nothing to show");
    }
}
