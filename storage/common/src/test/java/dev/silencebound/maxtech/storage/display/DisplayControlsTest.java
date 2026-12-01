package dev.silencebound.maxtech.storage.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DisplayControlsTest {
    @Test
    void everySourceIsInExactlyOneGroup() {
        Set<DisplaySourceKind> seen = EnumSet.noneOf(DisplaySourceKind.class);
        for (DisplayControls.Group group : DisplayControls.Group.values()) {
            for (DisplaySourceKind source : group.sources()) {
                assertTrue(seen.add(source), source + " is in two groups");
            }
        }
        assertEquals(EnumSet.allOf(DisplaySourceKind.class), seen);
    }

    @Test
    void sourcesOnlyOfferTheStylesTheyDraw() {
        for (DisplaySourceKind source : DisplaySourceKind.values()) {
            assertFalse(DisplayControls.modes(source).isEmpty(), source + " has no style");
            for (DisplayMode mode : DisplayControls.modes(source)) {
                assertTrue(mode == DisplayMode.VALUE || mode.drawnFor(source), mode + " is not drawn for " + source);
            }
        }
        assertFalse(DisplayControls.hasModes(DisplaySourceKind.ALARMS));
        assertFalse(DisplayControls.hasModes(DisplaySourceKind.TASK_BOARD));
        assertTrue(DisplayControls.modes(DisplaySourceKind.TOP_ITEMS).contains(DisplayMode.GRID));
        assertFalse(DisplayControls.modes(DisplaySourceKind.POWER_STORED).contains(DisplayMode.GRID));
        assertTrue(DisplayControls.modes(DisplaySourceKind.STORAGE_KINDS).contains(DisplayMode.STACK));
    }

    @Test
    void controlsFollowSourceAndStyle() {
        DisplaySettings power = DisplaySettings.DEFAULT;
        assertFalse(DisplayControls.usesWindow(power));
        assertTrue(DisplayControls.usesWindow(power.withMode(DisplayMode.LINE)));
        assertTrue(DisplayControls.usesTarget(power.withMode(DisplayMode.RING)));
        assertFalse(DisplayControls.usesTarget(power.withMode(DisplayMode.LINE)));
        assertTrue(DisplayControls.usesLight(power.withMode(DisplayMode.LIGHT)));
        // A style the source does not draw shows no controls of its own.
        assertFalse(DisplayControls.usesTarget(power.withSource(DisplaySourceKind.ALARMS).withMode(DisplayMode.RING)));
        assertTrue(DisplayControls.usesItem(DisplaySourceKind.TAG_COUNT));
        assertFalse(DisplayControls.usesItem(DisplaySourceKind.TEXT));
        assertEquals(DisplayControls.Editor.TASKS, DisplayControls.editor(DisplaySourceKind.TASK_BOARD));
        assertEquals(DisplayControls.Editor.NONE, DisplayControls.editor(DisplaySourceKind.ALARMS));
    }

    @Test
    void craftingCpusOffersOnlyItsTwoModes() {
        assertEquals(List.of(DisplayMode.CPU_LINE, DisplayMode.CPU_LIST),
                DisplayControls.modes(DisplaySourceKind.CRAFTING_CPUS));
        assertFalse(DisplayControls.modes(DisplaySourceKind.POWER_STORED).contains(DisplayMode.CPU_LINE));
        assertEquals(DisplayMode.CPU_LINE, DisplayControls.modeFor(DisplaySourceKind.CRAFTING_CPUS, DisplayMode.VALUE));
    }

    @Test
    void presetsUseStylesTheirSourceDraws() {
        for (DisplayPreset preset : DisplayPreset.values()) {
            assertTrue(DisplayControls.modes(preset.source()).contains(preset.mode()), preset + " style");
            assertEquals(preset.source(), preset.apply(DisplaySettings.DEFAULT).source());
        }
    }
}
