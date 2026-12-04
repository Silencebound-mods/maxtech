package dev.silencebound.maxtech.storage.terminal.encoding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The encoding terminal's window shows as many grid rows as fit the screen (owner 2026-12-04: 2 to 5, never off the
 * screen), and its pieces pass {@link LayoutCheck} on the small screens the owner plays on.
 */
class EncodingLayoutTest {
    @Test
    void rowsFollowTheScreenHeight() {
        assertEquals(2, EncodingLayout.fitting(240).rows(), "427 x 240");
        assertEquals(4, EncodingLayout.fitting(272).rows(), "432 x 272");
        assertEquals(4, EncodingLayout.fitting(1080 / 4).rows(), "1080p at GUI scale 4");
        assertEquals(5, EncodingLayout.fitting(1080 / 3).rows(), "1080p at GUI scale 3");
        assertEquals(5, EncodingLayout.fitting(1080 / 2).rows(), "1080p at GUI scale 2");
        assertEquals(2, EncodingLayout.fitting(100).rows(), "never fewer than two");
    }

    @Test
    void heights() {
        assertEquals(277, new EncodingLayout(5).height());
        assertEquals(259, new EncodingLayout(4).height());
        assertEquals(241, new EncodingLayout(3).height());
        assertEquals(223, new EncodingLayout(2).height());
    }

    @Test
    void theWindowFitsFromTheSmallestScreenUp() {
        for (int height = LayoutCheck.MIN_GUI_HEIGHT; height <= 600; height++) {
            EncodingLayout layout = EncodingLayout.fitting(height);
            int top = layout.top(height);
            assertTrue(top >= 0 && top + layout.height() <= height, "the window fits " + height);
            assertTrue(layout.tabY(EncodingLayout.TABS - 1) + EncodingLayout.TAB_HEIGHT <= layout.panelY()
                    + EncodingLayout.PANEL_HEIGHT, "the tabs stay level with the panel");
            assertTrue(layout.moreY() + EncodingLayout.MORE_HEIGHT <= layout.height(), "the popup stays inside");
        }
    }

    @Test
    void layoutCheckIsQuietOnTheOwnersScreens() {
        for (int[] screen : new int[][]{{427, 240}, {432, 272}, {LayoutCheck.MIN_GUI_WIDTH, LayoutCheck.MIN_GUI_HEIGHT},
                {640, 360}}) {
            for (boolean more : new boolean[]{false, true}) {
                List<String> problems = problems(screen[0], screen[1], more);
                assertEquals(List.of(), problems, screen[0] + "x" + screen[1] + (more ? " with the popup" : ""));
            }
        }
    }

    /** The screen's panels and widgets as {@code EncodingTerminalScreen} lays them out, through the check. */
    private static List<String> problems(int width, int height, boolean more) {
        EncodingLayout layout = EncodingLayout.fitting(height);
        int left = EncodingLayout.left(width);
        int top = layout.top(height);
        List<Box> panels = List.of(new Box("window", left, top, EncodingLayout.WIDTH, layout.height()),
                new Box("toolbar", left - EncodingLayout.TOOLBAR - EncodingLayout.TOOLBAR_GAP,
                        top + EncodingLayout.TOOLBAR_Y, EncodingLayout.TOOLBAR, EncodingLayout.TOOLBAR_HEIGHT));
        List<Box> widgets = new ArrayList<>();
        widgets.add(new Box("search", left + 78, top + 6, 100, 10));
        widgets.add(new Box("grid", left + 8, top + EncodingLayout.GRID_Y, 9 * EncodingLayout.CELL,
                layout.rows() * EncodingLayout.CELL));
        for (int i = 0; i < EncodingLayout.TOOL_BUTTONS; i++) {
            widgets.add(new Box("tool " + i, left - EncodingLayout.TOOLBAR - EncodingLayout.TOOLBAR_GAP + 3,
                    top + EncodingLayout.TOOL_BUTTONS_Y + i * 18, EncodingLayout.TOOL_BUTTON_WIDTH,
                    EncodingLayout.TOOL_BUTTON_HEIGHT));
        }
        int tools = top + layout.toolsY();
        for (int x : new int[]{9, 25, 41}) {
            widgets.add(new Box("switch " + x, left + x, tools, EncodingLayout.TOOL, EncodingLayout.TOOL));
        }
        widgets.add(new Box("save", left + EncodingLayout.SAVE_X, tools, EncodingLayout.SAVE_WIDTH, 16));
        widgets.add(new Box("gear", left + EncodingLayout.GEAR_X, tools + 1, EncodingLayout.TOOL, EncodingLayout.TOOL));
        for (int i = 0; i < EncodingLayout.TABS; i++) {
            widgets.add(new Box("tab " + i, left + EncodingLayout.WIDTH - 1, top + layout.tabY(i),
                    EncodingLayout.TAB_WIDTH, EncodingLayout.TAB_HEIGHT));
        }
        if (more) {
            int x = left + EncodingLayout.MORE_X;
            int y = top + layout.moreY();
            widgets.add(new Box("runs on", x + 8, y + 18, EncodingLayout.MORE_WIDTH - 16, 14));
            widgets.add(new Box("priority", x + 78, y + 37, 44, 13));
            widgets.add(new Box("amount", x + 78, y + 55, 44, 13));
            widgets.add(new Box("enabled", x + 8, y + 90, EncodingLayout.MORE_WIDTH - 16, 14));
        }
        return LayoutCheck.problems(width, height, panels, widgets);
    }
}
