package dev.silencebound.maxtech.lib.client.gui.accent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import java.util.List;
import org.junit.jupiter.api.Test;

class GuiSettingsTest {
    private static final int WIDTH = LayoutCheck.MIN_GUI_WIDTH;
    private static final int HEIGHT = LayoutCheck.MIN_GUI_HEIGHT;
    private static final Box PANEL = new Box("panel", 72, 40, 176, 166);
    private static final Box TAB = new Box("title tab", 78, 29, 60, 12);

    @Test
    void theButtonSitsAboveThePanelsTopRightCorner() {
        Box button = GuiSettings.place(WIDTH, HEIGHT, PANEL, TAB, List.of());
        assertNotNull(button);
        assertEquals(PANEL.right() - GuiSettings.BUTTON, button.x());
        assertEquals(PANEL.y() - GuiSettings.BUTTON, button.y());
        assertFalse(button.overlaps(PANEL) || button.overlaps(TAB));
    }

    @Test
    void theButtonMovesAwayFromWidgetsATitleTabAndTheWindowEdge() {
        Box widget = new Box("widget", PANEL.right() - 20, PANEL.y() - 14, 20, 14);
        Box beside = GuiSettings.place(WIDTH, HEIGHT, PANEL, TAB, List.of(widget));
        assertNotNull(beside);
        assertEquals(PANEL.right() + GuiSettings.MARGIN, beside.x(), "right of the panel when the strip is taken");
        // A window-wide panel whose title tab spans its top: only the window's top left corner, left of the tab, is
        // free.
        Box wide = new Box("panel", 0, 14, WIDTH, 200);
        Box longTab = new Box("title tab", 6 + GuiSettings.MARGIN + GuiSettings.BUTTON, 2, WIDTH - 19, 12);
        Box corner = GuiSettings.place(WIDTH, HEIGHT, wide, longTab, List.of());
        assertNotNull(corner);
        assertEquals(GuiSettings.MARGIN, corner.x(), "the window's top left corner");
        assertEquals(GuiSettings.MARGIN, corner.y());
        assertFalse(corner.overlaps(longTab) || corner.overlaps(wide), "never on the title or the panel");
        Box full = new Box("panel", 0, 0, WIDTH, HEIGHT);
        assertNull(GuiSettings.place(WIDTH, HEIGHT, full, null, List.of()), "no spot on a screen-filling panel");
    }

    @Test
    void aWidgetAddedOverTheButtonLaterIsNoticed() {
        Box button = GuiSettings.place(WIDTH, HEIGHT, PANEL, TAB, List.of());
        assertNotNull(button);
        GuiSettings.attach(button, WIDTH, HEIGHT);
        try {
            assertTrue(GuiSettings.covers(button.x() + button.width() - 1, button.y(), 20, 14), "one shared pixel");
            assertFalse(GuiSettings.covers(button.right(), button.y(), 20, 14), "touching the right edge");
            assertFalse(GuiSettings.covers(button.x(), button.y(), 0, 14), "an empty widget");
            Box moved = GuiSettings.place(WIDTH, HEIGHT, PANEL, TAB,
                    List.of(new Box("added", button.x() - 5, button.y(), 20, 11)));
            assertNotNull(moved);
            assertFalse(moved.equals(button), "placed elsewhere once the widget is there");
        } finally {
            GuiSettings.attach(null, 0, 0);
        }
        assertFalse(GuiSettings.covers(0, 0, WIDTH, HEIGHT), "no button, nothing covered");
    }

    @Test
    void screensWithoutAPanelUseAFreeWindowCorner() {
        Box topRight = new Box("close", WIDTH - 20, 0, 20, 20);
        Box button = GuiSettings.place(WIDTH, HEIGHT, null, null, List.of(topRight));
        assertNotNull(button);
        assertEquals(GuiSettings.MARGIN, button.x(), "top left when the top right is taken");
        assertTrue(LayoutCheck.problems(WIDTH, HEIGHT, List.of(), List.of(topRight, button)).isEmpty());
    }

    @Test
    void thePopoverStaysOnTheScreen() {
        Box low = new Box("button", WIDTH - 13, HEIGHT - 13, 11, 11);
        int top = GuiSettings.popoverY(low, HEIGHT);
        assertTrue(top + GuiSettings.height() < low.y(), "above a button near the bottom");
        Box left = new Box("button", 2, 2, 11, 11);
        assertEquals(0, GuiSettings.popoverX(left, WIDTH));
        assertEquals(left.bottom() + 1, GuiSettings.popoverY(left, HEIGHT));
    }

    @Test
    void rowsMapToThemesThenMotionLevels() {
        int x = 10;
        int top = 20;
        int themes = GuiSettings.themeRowsY(top);
        int motions = GuiSettings.motionRowsY(top);
        assertEquals(0, GuiSettings.choiceAt(x, top, x + GuiSettings.PAD + 1, themes));
        assertEquals(2, GuiSettings.choiceAt(x, top, x + GuiSettings.PAD + 1, themes + 2 * GuiSettings.ROW + 5));
        assertEquals(3, GuiSettings.choiceAt(x, top, x + GuiSettings.PAD + 1, motions));
        assertEquals(5, GuiSettings.choiceAt(x, top, x + GuiSettings.PAD + 1, motions + 3 * GuiSettings.ROW - 1));
        assertEquals(-1, GuiSettings.choiceAt(x, top, x + GuiSettings.PAD + 1, motions - 1), "headings are no choice");
        assertEquals(-1, GuiSettings.choiceAt(x, top, x, themes), "the edge is no choice");
    }
}
