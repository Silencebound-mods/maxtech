package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import dev.silencebound.maxtech.storage.terminal.TerminalLayout;
import dev.silencebound.maxtech.storage.terminal.TerminalPrefs;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The rail, its popups and the panel fit the window at every width, expanded or collapsed. */
class RailLayoutTest {
    private static final int[] WIDTHS = {320, 326, 360, 400, 426, 480, 640, 854};
    private static final int RIGHT_EXTRA = 19;
    /** The Items row, the three groups and a tab of its own. */
    private static final int SCREEN_ROWS = 5;
    /** The one Filter entry. */
    private static final int VIEW_ROWS = 1;
    /** The filter popup: slot band, kinds title and buttons, up to eight kinds, the craftable line. */
    private static final int FILTER_POPUP_HEIGHT = TerminalLayout.FILTER_STRIP_HEIGHT + 30 + 8 * 12 + 4 + 14;
    /** A full list of saved searches and the line that saves one. */
    private static final int SEARCH_LINES = TerminalPrefs.MAX_TABS + 1;

    @Test
    void terminalRailPopupsAndPanelStayOnScreen() {
        for (int screenWidth : WIDTHS) {
            for (boolean want : new boolean[]{true, false}) {
                RailLayout.Placement placed = RailLayout.place(screenWidth, TerminalScreen.WIDTH, 0, RIGHT_EXTRA, want);
                assertTrue(placed.visible(), "the terminal always has room for a rail at " + screenWidth);
                RailLayout.Rows rows = RailLayout.rows(placed.expanded(), VIEW_ROWS, SCREEN_ROWS,
                        RailLayout.SEARCHES_POPUP);
                int railRight = placed.railX() + placed.railWidth();
                int popupX = TerminalScreen.kindsX(railRight, screenWidth);
                int searchHeight = 14 + SEARCH_LINES * 12 + 4;
                List<Box> boxes = new ArrayList<>();
                boxes.add(new Box("Rail", placed.railX(), 0, placed.railWidth(), rows.height()));
                Box panelBox = new Box("Panel", placed.contentLeft(), 0, TerminalScreen.WIDTH, 240);
                boxes.add(panelBox);
                assertEquals(List.of(), LayoutCheck.problems(screenWidth, 240, List.of(), boxes),
                        "expanded " + placed.expanded() + " on a window " + screenWidth + " wide");
                // The label tab hangs off the panel's right edge by design, so it only must not overlap it.
                Box tab = new Box("Label tab", placed.contentLeft() + TerminalScreen.WIDTH, 200, RIGHT_EXTRA, 20);
                assertFalse(tab.overlaps(panelBox));
                assertEquals(List.of(), LayoutCheck.problems(screenWidth, 240, List.of(), List.of(boxes.get(0), tab)),
                        "rail and label tab on a window " + screenWidth + " wide");
                // The popups lie over the panel, so they are checked on their own.
                List<Box> popups = List.of(new Box("Kinds", popupX, 24, TerminalScreen.KINDS_WIDTH, 106),
                        new Box("Searches", popupX, 24, TerminalScreen.KINDS_WIDTH, searchHeight),
                        new Box("Filter", placed.contentLeft() + TerminalLayout.FILTER_STRIP_X,
                                TerminalLayout.FILTER_STRIP_Y, TerminalScreen.KINDS_WIDTH, FILTER_POPUP_HEIGHT));
                for (Box popup : popups) {
                    assertEquals(List.of(), LayoutCheck.problems(screenWidth, 240, List.of(popup), List.of()),
                            popup.name() + " popup on a window " + screenWidth + " wide");
                }
                assertTrue(popups.get(2).x() >= railRight, "the filter popup opens beside the rail, not over it");
            }
        }
    }

    /** The rail opens as the player left it at every window width; only a window with no room forces it collapsed. */
    @Test
    void theRailOpensInTheRememberedState() {
        TerminalPrefs<?> prefs = new TerminalPrefs<>();
        for (boolean remembered : new boolean[]{true, false}) {
            prefs.setRailExpanded(remembered);
            for (int screenWidth : WIDTHS) {
                RailLayout.Placement placed = RailLayout.place(screenWidth, TerminalScreen.WIDTH, 0, RIGHT_EXTRA,
                        prefs.railExpanded());
                assertEquals(remembered, placed.expanded(), "window " + screenWidth + " wide");
                assertTrue(placed.contentLeft() + TerminalScreen.WIDTH + RIGHT_EXTRA <= screenWidth);
            }
        }
        // The panel moves right to make room instead of the rail collapsing.
        RailLayout.Placement narrow = RailLayout.place(320, TerminalScreen.WIDTH, 0, RIGHT_EXTRA, true);
        assertTrue(narrow.expanded());
        assertTrue(narrow.contentLeft() > (320 - TerminalScreen.WIDTH) / 2);
    }

    @Test
    void aWindowWithNoRoomForcesCollapsedWithoutChangingTheChoice() {
        RailLayout.Placement tiny = RailLayout.place(250, TerminalScreen.WIDTH, 0, RIGHT_EXTRA, true);
        assertFalse(tiny.expanded());
        assertTrue(tiny.visible());
        TerminalPrefs<?> prefs = new TerminalPrefs<>();
        assertFalse(RailLayout.buttonSaves(tiny.expanded(), prefs.railExpanded()), "the button leaves the pref alone");
        assertTrue(RailLayout.buttonSaves(true, true), "collapsing a rail that shows expanded is the player's choice");
        assertTrue(RailLayout.buttonSaves(false, false), "so is expanding one the player collapsed");
        assertTrue(prefs.railExpanded());
    }

    @Test
    void nothingFloatsBetweenTheRailAndThePanel() {
        for (int screenWidth : WIDTHS) {
            RailLayout.Placement placed = RailLayout.place(screenWidth, TerminalScreen.WIDTH, 0, RIGHT_EXTRA, true);
            assertEquals(RailLayout.GAP, placed.contentLeft() - placed.railX() - placed.railWidth());
        }
    }

    @Test
    void anExpandedRailCollapsesWhenTheWindowIsTooNarrow() {
        assertTrue(RailLayout.place(320, 186, 0, RIGHT_EXTRA, true).expanded());
        assertFalse(RailLayout.place(320, 256, 0, 0, true).expanded());
        assertTrue(RailLayout.place(854, 186, 0, RIGHT_EXTRA, true).expanded());
        assertFalse(RailLayout.place(854, 186, 0, RIGHT_EXTRA, false).expanded());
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
            for (int searches : new int[]{RailLayout.SEARCHES_POPUP, SEARCH_LINES}) {
                RailLayout.Rows rows = RailLayout.rows(expanded, VIEW_ROWS, SCREEN_ROWS, searches);
                boolean inline = expanded && searches > 0;
                assertEquals(VIEW_ROWS + SCREEN_ROWS + (inline ? searches : 1), rows.rows().size());
                int previousBottom = 0;
                for (RailLayout.Row row : rows.rows()) {
                    assertTrue(row.y() >= previousBottom, "rows do not overlap");
                    previousBottom = row.y() + row.height();
                }
                assertTrue(previousBottom <= rows.collapseY());
                assertTrue(rows.collapseY() + RailLayout.COLLAPSE_HEIGHT <= rows.height());
                if (!inline) {
                    assertTrue(rows.height() <= LayoutCheck.MIN_GUI_HEIGHT, "fits the smallest window");
                }
            }
        }
    }

    @Test
    void theSearchesGroupListsEachSearchAndTheSaveLine() {
        RailLayout.Rows rows = RailLayout.rows(true, 2, 8, 4);
        List<RailLayout.Row> searches = rows.rows().stream().filter(row -> row.group() == RailLayout.Group.SEARCHES)
                .toList();
        assertEquals(4, searches.size());
        assertEquals(RailLayout.SEARCH_ROW, searches.getFirst().height());
        assertTrue(rows.headingSearchesY() >= 0);
        assertEquals(-1, RailLayout.rows(true, 2, 8, RailLayout.NO_SEARCHES).headingSearchesY());
    }

    @Test
    void aTerminalWithoutNetworkHasTheKindsRowAndSearches() {
        RailLayout.Rows rows = RailLayout.rows(true, 1, 0, RailLayout.SEARCHES_POPUP);
        assertEquals(2, rows.rows().size());
        assertEquals(-1, rows.headingScreensY());
    }
}
