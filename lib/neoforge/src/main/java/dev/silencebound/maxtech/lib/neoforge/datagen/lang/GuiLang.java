package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.api.client.gui.AccentEnergyBar;
import dev.silencebound.maxtech.lib.api.client.gui.AccentProgress;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTank;
import dev.silencebound.maxtech.lib.api.client.gui.GuiMotion;
import dev.silencebound.maxtech.lib.api.client.gui.GuiTheme;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.api.client.gui.tab.ScreenSettings;
import java.util.function.BiConsumer;

/** The screen components' shared texts: toggles, tanks, energy bars and progress. */
final class GuiLang {
    private GuiLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(ScreenComponents.ON_KEY, "on");
        lang.accept(ScreenComponents.OFF_KEY, "off");
        lang.accept(AccentTank.EMPTY_KEY, "Empty");
        lang.accept(AccentTank.AMOUNT_KEY, "%s / %s mB");
        lang.accept(AccentTank.UNIT_AMOUNT_KEY, "%s / %s");
        lang.accept(AccentTank.UNKNOWN_KEY, "Unknown");
        lang.accept(AccentEnergyBar.MU_KEY, "%s / %s MU");
        lang.accept(AccentEnergyBar.FE_KEY, "%s / %s FE");
        lang.accept(AccentProgress.PERCENT_KEY, "%s%%");
        lang.accept(AccentProgress.LEFT_KEY, "%s s left");
        lang.accept(InfoFormat.AGE_NOW_KEY, "now");
        lang.accept(InfoFormat.AGE_MINUTES_KEY, "%sm ago");
        lang.accept(InfoFormat.AGE_HOURS_KEY, "%sh ago");
        lang.accept(InfoFormat.AGE_DAYS_KEY, "%sd ago");
        lang.accept(ScreenSettings.TITLE_KEY, "Screen settings");
        lang.accept(ScreenSettings.THEME_KEY, "Theme");
        lang.accept(ScreenSettings.MOTION_KEY, "Motion");
        lang.accept(ScreenSettings.THEME_PREFIX + GuiTheme.DARK.configName(), "Dark");
        lang.accept(ScreenSettings.THEME_PREFIX + GuiTheme.LIGHT.configName(), "Light");
        lang.accept(ScreenSettings.THEME_PREFIX + GuiTheme.HIGH_CONTRAST.configName(), "High contrast");
        lang.accept(ScreenSettings.MOTION_PREFIX + GuiMotion.FULL.configName(), "Full");
        lang.accept(ScreenSettings.MOTION_PREFIX + GuiMotion.MINIMAL.configName(), "Minimal");
        lang.accept(ScreenSettings.MOTION_PREFIX + GuiMotion.OFF.configName(), "Off");
    }
}
