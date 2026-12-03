package dev.silencebound.maxtech.lib.api.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The layout check finds pieces off the screen and overlapping widgets, and the shared placement math. */
class LayoutCheckTest {
    @Test
    void aLayoutInsideTheScreenWithoutOverlapsPasses() {
        List<Box> widgets = List.of(new Box("back", 8, 200, 50, 16), new Box("next", 60, 200, 50, 16));
        assertEquals(List.of(), LayoutCheck.problems(320, 240, List.of(new Box("panel", 0, 0, 320, 240)), widgets));
    }

    @Test
    void widgetsThatShareAPixelOverlapButTouchingOnesDoNot() {
        Box a = new Box("a", 0, 0, 10, 10);
        assertTrue(a.overlaps(new Box("b", 9, 9, 10, 10)));
        assertFalse(a.overlaps(new Box("c", 10, 0, 10, 10)), "touching at the right edge");
        assertFalse(a.overlaps(new Box("d", 0, 10, 10, 10)), "touching at the bottom edge");
        assertFalse(a.overlaps(new Box("e", 2, 2, 0, 5)), "an empty box covers nothing");
        List<String> problems = LayoutCheck.problems(320, 240, List.of(),
                List.of(new Box("tab", 0, 0, 30, 14), new Box("search", 20, 4, 100, 12)));
        assertEquals(List.of("tab overlaps search"), problems);
    }

    @Test
    void piecesOffTheScreenAreReported() {
        List<String> problems = LayoutCheck.problems(320, 240, List.of(new Box("panel", 72, -10, 176, 260)),
                List.of(new Box("button", 300, 10, 30, 16)));
        assertEquals(2, problems.size(), problems.toString());
        assertTrue(problems.get(0).startsWith("panel "), problems.get(0));
        assertTrue(problems.get(1).startsWith("button "), problems.get(1));
    }

    @Test
    void panelsMayHoldWidgets() {
        assertEquals(List.of(), LayoutCheck.problems(320, 240, List.of(new Box("panel", 72, 37, 176, 166)),
                List.of(new Box("button", 80, 50, 40, 16))));
    }

    @Test
    void placementCentresAndKeepsTheTitleTabVisible() {
        // Room for the panel and its 12 px tab on both sides: centred.
        assertEquals(37, LayoutCheck.place(240, 166, 12));
        // Room for the tab but not twice over: the tab just fits and the bottom stays on the screen.
        assertEquals(12, LayoutCheck.place(240, 222, 12));
        assertEquals(12, LayoutCheck.place(240, 228, 12));
        // Less room than the tab: the panel stays whole, the tab gets what is left.
        assertEquals(2, LayoutCheck.place(240, 238, 12));
        assertEquals(0, LayoutCheck.place(240, 240, 12));
        // Longer than the screen: centred like vanilla, both ends cut.
        assertEquals(-10, LayoutCheck.place(240, 260, 12));
        assertEquals(72, LayoutCheck.place(320, 176, 0));
    }

    @Test
    void rowsFitTheRoomWithinBounds() {
        assertEquals(4, LayoutCheck.rows(125, 30, 3, 5));
        assertEquals(5, LayoutCheck.rows(400, 30, 3, 5));
        assertEquals(3, LayoutCheck.rows(10, 30, 3, 5));
    }

    @Test
    void widgetsKeepTwoPixelsApart() {
        Box a = new Box("a", 10, 10, 20, 12);
        assertEquals(0, a.gap(new Box("touching", 30, 10, 20, 12)));
        assertEquals(1, a.gap(new Box("one", 31, 10, 20, 12)));
        assertEquals(-1, a.gap(new Box("over", 29, 10, 20, 12)));
        assertEquals(List.of("a is 0 px from b"),
                LayoutCheck.problems(320, 240, List.of(), List.of(a, new Box("b", 10, 22, 20, 12))));
        assertEquals(List.of("a is 1 px from c"),
                LayoutCheck.problems(320, 240, List.of(), List.of(a, new Box("c", 31, 10, 20, 12))));
        assertEquals(List.of(), LayoutCheck.problems(320, 240, List.of(), List.of(a, new Box("d", 32, 10, 20, 12))),
                "two pixels are enough");
        assertEquals(List.of("a is 1 px from corner"),
                LayoutCheck.problems(320, 240, List.of(), List.of(a, new Box("corner", 31, 23, 5, 5))),
                "diagonal neighbours count too");
        assertEquals(List.of(), LayoutCheck.problems(320, 240, List.of(), List.of(a, new Box("far", 31, 30, 5, 5))),
                "far apart on one axis is enough");
        assertFalse(a.tooClose(new Box("empty", 31, 10, 0, 12)), "empty boxes are never reported");
    }

    @Test
    void runsOfTextAreCheckedAgainstWidgetsAndEachOther() {
        Box button = new Box("button", 100, 100, 40, 16);
        Box label = new Box("text \"Save\"", 104, 104, 24, 8);
        assertEquals(List.of(), LayoutCheck.problems(320, 240, List.of(), List.of(button), List.of(label)),
                "a label inside its button is the button's own");
        Box overlapping = new Box("text \"Amount\"", 70, 104, 31, 8);
        assertEquals(List.of("text \"Amount\" overlaps button"),
                LayoutCheck.problems(320, 240, List.of(), List.of(button), List.of(overlapping)),
                "a run reaching one pixel into a widget");
        Box near = new Box("text \"Amount\"", 70, 104, 29, 8);
        assertEquals(List.of("text \"Amount\" is 1 px from button"),
                LayoutCheck.problems(320, 240, List.of(), List.of(button), List.of(near)));
        Box line = new Box("text \"one\"", 10, 10, 30, 8);
        Box next = new Box("text \"two\"", 10, 19, 30, 8);
        assertEquals(List.of("text \"one\" is 1 px from text \"two\""),
                LayoutCheck.problems(320, 240, List.of(), List.of(), List.of(line, next)), "rows 9 px apart");
        Box spaced = new Box("text \"two\"", 10, 20, 30, 8);
        assertEquals(List.of(), LayoutCheck.problems(320, 240, List.of(), List.of(), List.of(line, spaced)),
                "rows 10 px apart");
        Box off = new Box("text \"long\"", 300, 10, 30, 8);
        assertEquals(1, LayoutCheck.problems(320, 240, List.of(), List.of(), List.of(off)).size(), "off the screen");
    }

    @Test
    void textIsRecordedOnlyWhileRecording() {
        LayoutCheck.text("ignored", 0, 0, 10, 8);
        assertFalse(LayoutCheck.recording());
        LayoutCheck.recordTexts();
        assertTrue(LayoutCheck.recording());
        LayoutCheck.text("Save", 4, 5, 20, 8);
        LayoutCheck.text("   ", 4, 20, 20, 8);
        assertEquals(List.of(new Box("text \"Save\"", 4, 5, 20, 8)), LayoutCheck.stopTexts());
        assertFalse(LayoutCheck.recording());
        assertEquals(List.of(), LayoutCheck.stopTexts());
    }

    @Test
    void textOutsideTheScissorIsNotRecordedAndTheVisiblePartIs() {
        LayoutCheck.recordTexts();
        // A scroll list clips to y 20..60: a run above it is hidden, one on its edge is cut, one inside is whole.
        LayoutCheck.text("hidden", 10, 4, 30, 8, 0, 20, 100, 60);
        LayoutCheck.text("edge", 10, 16, 30, 8, 0, 20, 100, 60);
        LayoutCheck.text("whole", 10, 30, 30, 8, 0, 20, 100, 60);
        List<Box> texts = LayoutCheck.stopTexts();
        assertEquals(List.of(new Box("text \"edge\"", 10, 20, 30, 4), new Box("text \"whole\"", 10, 30, 30, 8)), texts);
        // Hidden text under a visible run is no overlap; visible overlapping runs still are.
        assertEquals(0, LayoutCheck.problems(320, 240, List.of(), List.of(), List.of(texts.get(1))).size());
        LayoutCheck.recordTexts();
        LayoutCheck.text("a", 10, 30, 30, 8, 0, 20, 100, 60);
        LayoutCheck.text("b", 20, 32, 30, 8, 0, 20, 100, 60);
        assertEquals(1, LayoutCheck.problems(320, 240, List.of(), List.of(), LayoutCheck.stopTexts()).size());
    }
}
