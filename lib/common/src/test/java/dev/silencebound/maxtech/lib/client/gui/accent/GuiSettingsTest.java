package dev.silencebound.maxtech.lib.client.gui.accent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import org.junit.jupiter.api.Test;

class GuiSettingsTest {
    private static final int WIDTH = LayoutCheck.MIN_GUI_WIDTH;

    @Test
    void buttonAndPopoverFitTheSmallestGui() {
        LayoutCheck.Box button = new LayoutCheck.Box("button", GuiSettings.buttonX(WIDTH), GuiSettings.buttonY(),
                GuiSettings.BUTTON, GuiSettings.BUTTON);
        LayoutCheck.Box popover = new LayoutCheck.Box("popover", GuiSettings.popoverX(WIDTH), GuiSettings.popoverY(),
                GuiSettings.WIDTH, GuiSettings.height());
        assertTrue(button.inside(WIDTH, LayoutCheck.MIN_GUI_HEIGHT));
        assertTrue(popover.inside(WIDTH, LayoutCheck.MIN_GUI_HEIGHT));
        assertTrue(!button.overlaps(popover), "the popover opens below its button");
    }

    @Test
    void rowsMapToThemesThenMotionLevels() {
        int x = GuiSettings.popoverX(WIDTH) + GuiSettings.PAD + 1;
        int themes = GuiSettings.themeRowsY(GuiSettings.popoverY());
        int motions = GuiSettings.motionRowsY(GuiSettings.popoverY());
        assertEquals(0, GuiSettings.choiceAt(WIDTH, x, themes));
        assertEquals(2, GuiSettings.choiceAt(WIDTH, x, themes + 2 * GuiSettings.ROW + 5));
        assertEquals(3, GuiSettings.choiceAt(WIDTH, x, motions));
        assertEquals(5, GuiSettings.choiceAt(WIDTH, x, motions + 3 * GuiSettings.ROW - 1));
        assertEquals(-1, GuiSettings.choiceAt(WIDTH, x, motions - 1), "the motion heading is no choice");
        assertEquals(-1, GuiSettings.choiceAt(WIDTH, x, motions + 3 * GuiSettings.ROW));
        assertEquals(-1, GuiSettings.choiceAt(WIDTH, GuiSettings.popoverX(WIDTH), themes), "the edge is no choice");
    }
}
