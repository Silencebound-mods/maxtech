package dev.silencebound.maxtech.lib.api.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The dropdown's selection and wheel cycling, the status line's count and expanding, and their shared list. */
class PopoverWidgetsTest {
    @Test
    void theWheelCyclesThroughTheOptionsAndWraps() {
        assertEquals(1, AccentDropdown.cycle(0, 3, AccentDropdown.wheelSteps(-1.0)), "down is the next option");
        assertEquals(2, AccentDropdown.cycle(0, 3, AccentDropdown.wheelSteps(1.0)),
                "up from the first wraps to the last");
        assertEquals(0, AccentDropdown.cycle(2, 3, 1), "past the last wraps to the first");
        assertEquals(1, AccentDropdown.cycle(-1, 3, 1), "an unknown current option counts from the first");
        assertEquals(1, AccentDropdown.cycle(7, 3, 1));
        assertEquals(-1, AccentDropdown.cycle(0, 0, 1), "no options, nothing to pick");
        assertEquals(0, AccentDropdown.wheelSteps(0.0));
        assertEquals(1, AccentDropdown.wheelSteps(-0.25), "a smooth-scrolling wheel's small turn still steps");
    }

    @Test
    void theCurrentOptionIsFoundAmongTheOptions() {
        AccentStatus[] options = AccentStatus.values();
        assertEquals(2, AccentDropdown.indexOf(options, AccentStatus.ERROR));
        assertEquals(-1, AccentDropdown.indexOf(new AccentStatus[]{AccentStatus.OK}, AccentStatus.OFF));
    }

    @Test
    void theFaceKeepsRoomForTheChevron() {
        int face = AccentDropdown.faceWidth(50);
        assertEquals(50 + 3 * AccentDropdown.PAD + AccentDropdown.CHEVRON, face);
        assertEquals(50, AccentDropdown.textRoom(face));
        assertEquals(0, AccentDropdown.textRoom(4));
    }

    @Test
    void theListOpensUnderTheWidgetOrOverItAndStaysOnTheScreen() {
        int height = PopoverList.height(3);
        assertEquals(3 * Accent.ROW + 2, height);
        assertEquals(AccentDropdown.LIST_MAX_HEIGHT, PopoverList.height(40), "at most eight rows");
        assertEquals(117, PopoverList.top(100, 16, height, 240), "one pixel under the widget");
        assertEquals(200 - 1 - height, PopoverList.top(200, 16, height, 240), "over it near the bottom");
        assertEquals(100 - PopoverList.height(40), PopoverList.top(10, 16, PopoverList.height(40), 100),
                "neither fits: kept on the screen");
        assertEquals(220, PopoverList.left(300, 100, 320), "moved left to stay on the screen");
        assertEquals(0, PopoverList.left(-4, 100, 320));
    }

    @Test
    void rowsAreHitWhereTheyAreDrawnAndTheListScrolls() {
        int top = 50;
        assertEquals(-1, PopoverList.rowAt(top, 0, 3, top), "the edge");
        assertEquals(0, PopoverList.rowAt(top, 0, 3, top + 1));
        assertEquals(1, PopoverList.rowAt(top, 0, 3, top + 1 + Accent.ROW));
        assertEquals(-1, PopoverList.rowAt(top, 0, 3, top + 1 + 3 * Accent.ROW), "below the last row");
        assertEquals(12, PopoverList.rowAt(top, 10, 20, top + 1 + 2 * Accent.ROW), "scrolled by ten");
        assertEquals(0, PopoverList.offsetShowing(7, 20), "the current option on the first page");
        assertEquals(3, PopoverList.offsetShowing(10, 20), "a later one is the last row shown");
        assertEquals(12, PopoverList.offsetShowing(19, 20));
        assertEquals(1, PopoverList.scrolled(0, 20, -1.0), "down scrolls on");
        assertEquals(0, PopoverList.scrolled(0, 20, 1.0), "not before the first row");
        assertEquals(12, PopoverList.scrolled(12, 20, -1.0), "not past the last page");
        assertEquals(0, PopoverList.scrolled(0, 5, -1.0), "a short list does not scroll");
    }

    @Test
    void theStatusLineCountsAndOpensOnlyWithDetails() {
        assertEquals("", StatusLine.countText(0));
        assertEquals("", StatusLine.countText(-2));
        assertEquals("(1)", StatusLine.countText(1));
        assertEquals("(12)", StatusLine.countText(12));
        assertFalse(StatusLine.expandable(0), "nothing to show: a plain line");
        assertTrue(StatusLine.expandable(2));
        int plain = StatusLine.textRoom(200, 0, false);
        assertEquals(200 - StatusLine.TEXT_X - StatusLine.PAD, plain);
        assertEquals(plain - 15 - StatusLine.PAD, StatusLine.textRoom(200, 15, false), "the count is never cut");
        assertEquals(plain - 15 - 2 * StatusLine.PAD - StatusLine.CHEVRON, StatusLine.textRoom(200, 15, true));
        assertEquals(0, StatusLine.textRoom(10, 15, true));
    }
}
