package dev.silencebound.maxtech.storage.display.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.display.template.LayoutScript;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Where a layout script's widgets go: row and column widths, heights and the grid's wrapping. */
class ScriptLayoutTest {
    private static ScriptLayout.Result place(String text) {
        LayoutScript script = LayoutScript.parse("#script\n" + text, 24, 32, Set.of("minecraft:diamond")::contains);
        assertTrue(script.ok(), script.problems().toString());
        return ScriptLayout.place(script);
    }

    @Test
    void aLoneWidgetTakesTheFullWidth() {
        ScriptLayout.Result result = place("big 5");
        ScriptLayout.Cell cell = result.cells().getFirst();
        assertEquals(0, cell.x());
        assertEquals(ScriptLayout.WIDTH, cell.w());
        assertEquals(26, cell.h());
        assertEquals(26, result.height());
    }

    @Test
    void rowWidgetsShareTheWidthAndAnIconKeepsItsSquare() {
        ScriptLayout.Result result = place("row: icon diamond | big 5 | ring 1");
        List<ScriptLayout.Cell> cells = result.cells();
        assertEquals(ScriptLayout.ICON, cells.get(0).w());
        int each = (ScriptLayout.WIDTH - 2 * ScriptLayout.GAP - ScriptLayout.ICON) / 2;
        assertEquals(each, cells.get(1).w());
        assertEquals(ScriptLayout.ICON + ScriptLayout.GAP, cells.get(1).x());
        assertEquals(cells.get(1).x() + each + ScriptLayout.GAP, cells.get(2).x());
        assertTrue(cells.get(2).x() + cells.get(2).w() <= ScriptLayout.WIDTH);
        assertEquals(40, result.height(), "the row is as tall as its tallest widget");
    }

    @Test
    void columnsFillLeftToRightThenDown() {
        ScriptLayout.Result result = place("columns 2\n  big 1\n  ring 2\n  big 3");
        List<ScriptLayout.Cell> cells = result.cells();
        int w = (ScriptLayout.WIDTH - ScriptLayout.GAP) / 2;
        assertEquals(w, cells.get(0).w());
        assertEquals(0, cells.get(0).x());
        assertEquals(w + ScriptLayout.GAP, cells.get(1).x());
        assertEquals(0, cells.get(0).y());
        assertEquals(0, cells.get(1).y());
        assertEquals(40, cells.get(0).h(), "a column row is as tall as its tallest cell");
        assertEquals(40 + ScriptLayout.ROW_GAP, cells.get(2).y());
        assertEquals(0, cells.get(2).x());
        assertEquals(40 + ScriptLayout.ROW_GAP + 26, result.height());
    }

    @Test
    void blocksStackWithAGap() {
        ScriptLayout.Result result = place("text a\ntext b");
        assertEquals(ScriptLayout.LINE + ScriptLayout.ROW_GAP, result.cells().get(1).y());
        assertEquals(2 * ScriptLayout.LINE + ScriptLayout.ROW_GAP, result.height());
    }

    @Test
    void gridWrapsByItsWidthAndTableGrowsByItsItems() {
        assertEquals(4, ScriptLayout.perRow(ScriptLayout.WIDTH));
        assertEquals(ScriptLayout.GRID_HEIGHT, place("grid {top 1} {top 2} {top 3} {top 4}").height());
        assertEquals(2 * ScriptLayout.GRID_HEIGHT, place("grid {top 1} {top 2} {top 3} {top 4} {top 5}").height());
        assertEquals(1, ScriptLayout.perRow(10));
        assertEquals(3 * ScriptLayout.LINE, place("table {top 1} {top 2} {top 3}").height());
    }

    @Test
    void everyCellStaysInsideTheSurface() {
        ScriptLayout.Result result = place(
                "row: big 1 | big 2 | big 3 | big 4 | big 5 | big 6\ncolumns 3\n  gauge 1\n  gauge 2\n  gauge 3\n  gauge 4");
        for (ScriptLayout.Cell cell : result.cells()) {
            assertTrue(cell.x() >= 0 && cell.x() + cell.w() <= ScriptLayout.WIDTH, cell.toString());
            assertTrue(cell.y() + cell.h() <= result.height(), cell.toString());
        }
    }

    @Test
    void aJobWidgetIsAHeaderAndFourRowsTall() {
        ScriptLayout.Result result = place("steps");
        assertEquals(ScriptLayout.LINE * (1 + ScriptLayout.JOB_ROWS), result.height());
    }
}
