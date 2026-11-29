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

    private StyleTexts() {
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
    }
}
