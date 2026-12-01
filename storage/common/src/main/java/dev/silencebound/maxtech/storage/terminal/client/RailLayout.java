package dev.silencebound.maxtech.storage.terminal.client;

import java.util.ArrayList;
import java.util.List;

/**
 * The geometry of the terminal's left rail (owner 2026-12-01, variant C), without any game class so it can be tested:
 * where the rail and the screen it sits beside go on a window, and where each of its rows is. The rail has a "View"
 * group (filters) and a "Screens" group, each with a heading when expanded, and a collapse button at the bottom.
 */
final class RailLayout {
    static final int EXPANDED_WIDTH = 92;
    static final int COLLAPSED_WIDTH = 24;
    /** Space between the rail and what is left of the screen's panel. */
    static final int GAP = 2;
    /** An expanded row's height; the 16 px icon overlaps its edge by a pixel, which its sprite leaves empty. */
    static final int ROW = 15;
    /** A collapsed row's height: the icon in a button. */
    static final int ICON_ROW = 17;
    static final int PAD = 3;
    static final int HEADING = 10;
    static final int GROUP_GAP = 4;
    static final int COLLAPSE_HEIGHT = 13;

    private RailLayout() {
    }

    /**
     * Where the rail and the panel go.
     *
     * @param contentLeft
     *            the panel's left edge
     * @param railX
     *            the rail's left edge
     * @param railWidth
     *            the rail's width, 0 when it does not fit
     * @param expanded
     *            whether the rail shows labels
     */
    record Placement(int contentLeft, int railX, int railWidth, boolean expanded) {
        boolean visible() {
            return railWidth > 0;
        }
    }

    /** Which group a row is in. */
    enum Group {
        VIEW, SCREENS, SEARCHES
    }

    /** Rows of the inline saved searches: plain text lines. */
    static final int SEARCH_ROW = 12;
    /** {@code searchRows} value for no Searches group. */
    static final int NO_SEARCHES = 0;
    /** {@code searchRows} value for one row that opens the searches popup (collapsed rail, or no room inline). */
    static final int SEARCHES_POPUP = -1;

    /**
     * One row: {@code index} counts within its group, {@code y} is relative to the rail's top.
     */
    record Row(Group group, int index, int y, int height) {
    }

    /** The rows of a rail and its size. */
    record Rows(List<Row> rows, int headingViewY, int headingScreensY, int headingSearchesY, int collapseY,
            int height) {
    }

    /**
     * Places a panel {@code contentWidth} wide on a window {@code screenWidth} wide, with the rail left of it and of
     * the {@code leftExtra} px the panel's own strips take. Centred when there is room; else the panel moves right to
     * make room, the rail collapses when {@code wantExpanded} does not fit, and with no room even for the collapsed
     * rail it is left out (width 0). {@code rightExtra} is what hangs off the panel's right edge.
     */
    static Placement place(int screenWidth, int contentWidth, int leftExtra, int rightExtra, boolean wantExpanded) {
        int centred = (screenWidth - contentWidth) / 2;
        for (int attempt = wantExpanded ? 0 : 1; attempt < 2; attempt++) {
            boolean expanded = attempt == 0;
            int railWidth = expanded ? EXPANDED_WIDTH : COLLAPSED_WIDTH;
            int left = Math.max(centred, railWidth + GAP + leftExtra);
            if (left + contentWidth + rightExtra <= screenWidth) {
                return new Placement(left, left - leftExtra - GAP - railWidth, railWidth, expanded);
            }
        }
        return new Placement(Math.max(centred, 0), 0, 0, false);
    }

    /**
     * Whether the rail's collapse button may change the player's saved choice: not while the rail shows collapsed only
     * because the window has no room for it expanded.
     */
    static boolean buttonSaves(boolean placedExpanded, boolean savedExpanded) {
        return placedExpanded || !savedExpanded;
    }

    /**
     * The rows for {@code viewRows} in the View group, {@code screenRows} in the Screens group and the Searches group
     * as {@code searchRows} says: {@link #NO_SEARCHES}, {@link #SEARCHES_POPUP} or the number of inline lines.
     */
    static Rows rows(boolean expanded, int viewRows, int screenRows, int searchRows) {
        int step = expanded ? ROW : ICON_ROW;
        List<Row> rows = new ArrayList<>(viewRows + screenRows + Math.max(searchRows, 1));
        int y = PAD;
        int headingView = -1;
        int headingScreens = -1;
        int headingSearches = -1;
        boolean any = false;
        if (viewRows > 0) {
            if (expanded) {
                headingView = y;
                y += HEADING;
            }
            for (int i = 0; i < viewRows; i++) {
                rows.add(new Row(Group.VIEW, i, y, step));
                y += step;
            }
            any = true;
        }
        if (screenRows > 0) {
            if (any) {
                y += GROUP_GAP;
            }
            if (expanded) {
                headingScreens = y;
                y += HEADING;
            }
            for (int i = 0; i < screenRows; i++) {
                rows.add(new Row(Group.SCREENS, i, y, step));
                y += step;
            }
            any = true;
        }
        if (searchRows != NO_SEARCHES) {
            if (any) {
                y += GROUP_GAP;
            }
            if (searchRows == SEARCHES_POPUP || !expanded) {
                rows.add(new Row(Group.SEARCHES, 0, y, step));
                y += step;
            } else {
                headingSearches = y;
                y += HEADING;
                for (int i = 0; i < searchRows; i++) {
                    rows.add(new Row(Group.SEARCHES, i, y, SEARCH_ROW));
                    y += SEARCH_ROW;
                }
            }
        }
        y += GROUP_GAP;
        int collapseY = y;
        return new Rows(List.copyOf(rows), headingView, headingScreens, headingSearches, collapseY,
                collapseY + COLLAPSE_HEIGHT + PAD);
    }
}
