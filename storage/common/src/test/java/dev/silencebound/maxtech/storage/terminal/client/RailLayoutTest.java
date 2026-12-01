package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The rail, the panel and its strips fit the window at every width, expanded or collapsed. */
class RailLayoutTest {
    private static final int[] WIDTHS = {320, 326, 360, 400, 426, 480, 640, 854};
    private static final int LEFT_EXTRA = 28;
    private static final int RIGHT_EXTRA = 19;
    /** The Items row and every registered tab (seven today, one spare). */
    private static final int SCREEN_ROWS = 9;

    @Test
    void terminalRailAndPanelStayOnScreen() {
        for (int screenWidth : WIDTHS) {
            for (boolean want : new boolean[]{true, false}) {
                RailLayout.Placement placed = RailLayout.place(screenWidth, 186, LEFT_EXTRA, RIGHT_EXTRA, want);
                assertTrue(placed.visible(), "the terminal always has room for a rail at " + screenWidth);
                List<Box> boxes = new ArrayList<>();
                RailLayout.Rows rows = RailLayout.rows(placed.expanded(), 2, SCREEN_ROWS);
                boxes.add(new Box("Rail", placed.railX(), 0, placed.railWidth(), rows.height()));
                boxes.add(new Box("Searches", placed.contentLeft() - LEFT_EXTRA, 8, LEFT_EXTRA - 2, 100));
                boxes.add(new Box("Panel", placed.contentLeft(), 0, 186, 240));
                boxes.add(new Box("Label tab", placed.contentLeft() + 186, 200, RIGHT_EXTRA, 20));
                assertEquals(List.of(), LayoutCheck.problems(screenWidth, 240, List.of(), boxes),
                        "expanded " + placed.expanded() + " on a window " + screenWidth + " wide");
            }
        }
    }

    @Test
    void anExpandedRailCollapsesWhenTheWindowIsTooNarrow() {
        assertFalse(RailLayout.place(320, 186, LEFT_EXTRA, RIGHT_EXTRA, true).expanded());
        assertTrue(RailLayout.place(854, 186, LEFT_EXTRA, RIGHT_EXTRA, true).expanded());
        assertFalse(RailLayout.place(854, 186, LEFT_EXTRA, RIGHT_EXTRA, false).expanded());
    }

    @Test
    void subScreenRailFitsOrIsLeftOut() {
        for (int screenWidth : WIDTHS) {
            for (int panel : new int[]{210, 256, 300}) {
                RailLayout.Placement placed = RailLayout.place(screenWidth, panel, 0, 0, true);
                List<Box> boxes = new ArrayList<>();
                boxes.add(new Box("Panel", placed.contentLeft(), 0, panel, 240));
                boxes.add(new Box("Rail", placed.railX(), 0, placed.railWidth(), 200));
                assertEquals(List.of(), LayoutCheck.problems(screenWidth, 240, List.of(), boxes),
                        "panel " + panel + " on a window " + screenWidth + " wide");
            }
        }
        assertFalse(RailLayout.place(320, 300, 0, 0, true).visible(), "no room: the Back buttons come back");
    }

    @Test
    void rowsStayInsideTheRailAndInOrder() {
        for (boolean expanded : new boolean[]{true, false}) {
            RailLayout.Rows rows = RailLayout.rows(expanded, 2, SCREEN_ROWS);
            assertEquals(2 + SCREEN_ROWS, rows.rows().size());
            int previousBottom = 0;
            for (RailLayout.Row row : rows.rows()) {
                assertTrue(row.y() >= previousBottom, "rows do not overlap");
                previousBottom = row.y() + row.height();
            }
            assertTrue(previousBottom <= rows.collapseY());
            assertTrue(rows.collapseY() + RailLayout.COLLAPSE_HEIGHT <= rows.height());
            assertTrue(rows.height() <= LayoutCheck.MIN_GUI_HEIGHT, "fits the smallest window: " + rows.height());
        }
    }

    @Test
    void aTerminalWithoutNetworkHasTheKindsRowOnly() {
        RailLayout.Rows rows = RailLayout.rows(true, 1, 0);
        assertEquals(1, rows.rows().size());
        assertEquals(-1, rows.headingScreensY());
    }
}
