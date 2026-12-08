package dev.silencebound.maxtech.lib.api.client.gui.tab;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.GuiMotion;
import dev.silencebound.maxtech.lib.api.client.gui.GuiTheme;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.Motion;
import java.util.Arrays;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;

/**
 * The "Screen settings" side tab every MaxTech screen carries as the last tab of its column (owner decision
 * 2026-12-08): its flyout lets the player pick the GUI theme and the motion level, which write Lib's client config, and
 * the screen changes at once. {@link TabColumn} adds it to every column by itself and Lib's client glue gives a screen
 * that has no column one holding only this tab; mods do not declare it. Client thread only.
 */
public final class ScreenSettings {
    /** Lang key of the tab's tooltip and the flyout's title. */
    public static final String TITLE_KEY = "maxtech_lib.gui.settings.title";
    /** Lang key of the theme row. */
    public static final String THEME_KEY = "maxtech_lib.gui.settings.theme";
    /** Lang key of the motion row. */
    public static final String MOTION_KEY = "maxtech_lib.gui.settings.motion";
    /** Lang key prefix of a theme's name, followed by its config name. */
    public static final String THEME_PREFIX = "maxtech_lib.gui.settings.theme.";
    /** Lang key prefix of a motion level's name, followed by its config name. */
    public static final String MOTION_PREFIX = "maxtech_lib.gui.settings.motion.";

    /** Three sliders with knobs of one size, as the settings icon. */
    private static final Icon ICON = Icon.glyph(".#.......", "#########", ".#.......", "......#..", "#########",
            "......#..", "....#....", "#########", "....#....");
    private static final GuiTheme[] THEMES = GuiTheme.values();
    private static final GuiMotion[] MOTIONS = GuiMotion.values();

    private static volatile Consumer<String> themeWriter = name -> {
    };
    private static volatile Consumer<String> motionWriter = name -> {
    };

    private ScreenSettings() {
    }

    /**
     * Sets where a picked theme and motion level are saved, each by config name; Lib calls it once at client init with
     * its client config. Until then picking changes nothing.
     */
    @ApiStatus.Internal
    public static void setWriters(Consumer<String> theme, Consumer<String> motion) {
        themeWriter = theme;
        motionWriter = motion;
    }

    /** The tab's icon. */
    public static Icon icon() {
        return ICON;
    }

    /** The tab's title. */
    public static Component title() {
        return Component.translatable(TITLE_KEY);
    }

    /** A new flyout with a theme row and a motion row; a left click steps to the next choice, a right click back. */
    public static SettingsFlyout flyout() {
        return new SettingsFlyout(SettingsFlyout.ROW_WIDTH).row(Component.translatable(THEME_KEY),
                () -> Component.translatable(THEME_PREFIX + Accent.guiTheme().configName()),
                () -> themeWriter.accept(next(THEMES, Accent.guiTheme(), 1).configName()),
                () -> themeWriter.accept(next(THEMES, Accent.guiTheme(), -1).configName()), () -> 0,
                key -> Component.empty()).row(Component.translatable(MOTION_KEY),
                        () -> Component.translatable(MOTION_PREFIX + Motion.level().configName()),
                        () -> motionWriter.accept(next(MOTIONS, Motion.level(), 1).configName()),
                        () -> motionWriter.accept(next(MOTIONS, Motion.level(), -1).configName()), () -> 0,
                        key -> Component.empty());
    }

    /** The choice {@code step} places from {@code current}, wrapping around. */
    static <T> T next(T[] choices, T current, int step) {
        return choices[Math.floorMod(Arrays.asList(choices).indexOf(current) + step, choices.length)];
    }

    /** The tab for a column that has no other tabs, last in the order. */
    public static SideTabs.Tab tab() {
        return SideTabs.Tab.of(ICON, title(), flyout()).order(Integer.MAX_VALUE);
    }
}
