package dev.silencebound.maxtech.storage.display;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Lib's layout check over every view of the display settings screen: no widget leaves the panel or overlaps one. */
class DisplaySetupLayoutTest {
    /** The grid and the picker hide the inventory, so they may use the whole panel; the settings stop above it. */
    private static List<String> check(List<Box> widgets, int height) {
        return LayoutCheck.problems(DisplayMenu.WIDTH, height, List.of(), widgets);
    }

    @Test
    void presetGridIsClean() {
        assertEquals(List.of(), check(DisplaySetupLayout.presets(), DisplayMenu.HEIGHT));
    }

    @Test
    void sourcePickerIsClean() {
        assertEquals(List.of(), check(DisplaySetupLayout.picker(), DisplayMenu.HEIGHT));
        assertEquals(DisplaySourceKind.values().length, DisplaySetupLayout.pickerCells().size());
    }

    @Test
    void settingsAreCleanForEverySourceAndStyle() {
        List<String> problems = new ArrayList<>();
        for (DisplaySourceKind source : DisplaySourceKind.values()) {
            for (DisplayMode mode : DisplayControls.modes(source)) {
                DisplaySettings settings = DisplaySettings.DEFAULT.withSource(source).withMode(mode);
                for (String problem : check(DisplaySetupLayout.settings(settings), DisplayMenu.INVENTORY_Y)) {
                    problems.add(source + "/" + mode + ": " + problem);
                }
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void customSettingsAreClean() {
        DisplaySettings custom = DisplaySettings.DEFAULT.withTemplate("{bytes used}");
        assertEquals(List.of(), check(DisplaySetupLayout.settings(custom), DisplayMenu.INVENTORY_Y));
    }

    /** The icon button is a control of the tag count only (not on its ticker), next to the window or the target. */
    @Test
    void iconButtonBelongsToTagCountOnly() {
        for (DisplaySourceKind source : DisplaySourceKind.values()) {
            for (DisplayMode mode : DisplayControls.modes(source)) {
                DisplaySettings settings = DisplaySettings.DEFAULT.withSource(source).withMode(mode);
                boolean has = DisplaySetupLayout.settings(settings).contains(DisplaySetupLayout.ICON)
                        || DisplaySetupLayout.settings(settings).contains(DisplaySetupLayout.ICON_BELOW);
                boolean expected = source == DisplaySourceKind.TAG_COUNT
                        && !(mode == DisplayMode.TICKER && mode.drawnFor(source));
                assertEquals(expected, has, source + "/" + mode);
            }
        }
        assertEquals(DisplaySetupLayout.ICON_BELOW, DisplaySetupLayout
                .icon(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.TAG_COUNT).withMode(DisplayMode.PROGRESS)));
    }
}
