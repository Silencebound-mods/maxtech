package dev.silencebound.maxtech.storage.terminal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class TerminalLayoutTest {
    private static final int SLOT = 16;

    @Test
    void craftingTerminalIsAsHighAsAPlainOne() {
        for (int extra : new int[]{0, 3}) {
            TerminalLayout plain = new TerminalLayout(extra, false);
            TerminalLayout crafting = new TerminalLayout(extra, true);
            assertEquals(plain.height(), crafting.height());
            assertEquals(plain.statusY(), crafting.statusY());
            assertEquals(plain.inventoryY(), crafting.inventoryY());
            assertEquals(plain.itemRows() - TerminalLayout.PANEL_ROWS, crafting.itemRows());
        }
        assertEquals(240, new TerminalLayout(0, true).height(), "the base layout fits a 240 high window");
        assertTrue(new TerminalLayout(0, true).itemRows() >= 2, "the item grid keeps at least two rows");
    }

    @Test
    void panelFitsBetweenItemGridAndStatusLine() {
        for (int extra : new int[]{0, 3}) {
            TerminalLayout layout = new TerminalLayout(extra, true);
            int top = TerminalLayout.GRID_Y + layout.itemRows() * TerminalLayout.CELL;
            assertEquals(top, layout.panelY());
            int[][] boxes = boxes(layout);
            for (int i = 0; i < boxes.length; i++) {
                int[] box = boxes[i];
                assertTrue(box[1] >= top, "below the item grid: " + i);
                assertTrue(box[1] + box[3] <= layout.statusY() - 2, "above the status line: " + i);
                assertTrue(box[0] >= TerminalLayout.GRID_X - 1, "inside the left edge: " + i);
                assertTrue(box[0] + box[2] <= TerminalLayout.WIDTH - 7, "inside the right edge: " + i);
                for (int j = i + 1; j < boxes.length; j++) {
                    assertTrue(!overlap(box, boxes[j]), "boxes " + i + " and " + j + " overlap");
                }
            }
        }
    }

    /**
     * No size makes the panel taller than the window, fill takes every row that fits, and tall adds its rows only when
     * they fit (B09 item 21c).
     */
    @Test
    void sizesNeverPassTheWindow() {
        for (boolean panel : new boolean[]{false, true}) {
            for (int window = TerminalLayout.BASE_HEIGHT; window <= 1200; window++) {
                for (TerminalSize size : TerminalSize.values()) {
                    TerminalLayout layout = TerminalLayout.of(size, window, panel);
                    assertTrue(layout.height() <= window, size + " in a window " + window + " high");
                }
                TerminalLayout fill = TerminalLayout.of(TerminalSize.FIT, window, panel);
                assertTrue(fill.height() + TerminalLayout.CELL > window, "fit leaves no room for a row: " + window);
                assertEquals(TerminalLayout.BASE_HEIGHT, TerminalLayout.of(TerminalSize.SMALL, window, panel).height());
            }
        }
        assertEquals(0, TerminalLayout.extraRows(TerminalSize.MEDIUM, 240, false), "no room for medium rows");
        assertEquals(2, TerminalLayout.extraRows(TerminalSize.MEDIUM, 280, false), "room for two of the three");
        assertEquals(3, TerminalLayout.extraRows(TerminalSize.MEDIUM, 294, false));
        assertEquals(3, TerminalLayout.extraRows(TerminalSize.MEDIUM, 1000, true), "medium stays three rows");
        assertEquals(6, TerminalLayout.extraRows(TerminalSize.TALL, 1000, true), "tall stays six rows");
        assertEquals(8, TerminalLayout.extraRows(TerminalSize.FIT, 400, false));
        assertEquals(42, TerminalLayout.extraRows(TerminalSize.FIT, 1000, true));
    }

    /** Item rows per preset in a tall window: the same step each time; the crafting and pattern panels take four. */
    @Test
    void presetsStepByTheSameRows() {
        int[] plain = {6, 9, 12};
        int[] withPanel = {2, 5, 8};
        TerminalSize[] presets = {TerminalSize.SMALL, TerminalSize.MEDIUM, TerminalSize.TALL};
        for (int i = 0; i < presets.length; i++) {
            assertEquals(plain[i], TerminalLayout.of(presets[i], 1000, false).itemRows(), "plain " + presets[i]);
            assertEquals(withPanel[i], TerminalLayout.of(presets[i], 1000, true).itemRows(), "panel " + presets[i]);
        }
    }

    /** Fit gains one row for every 18 pixels of window height and never overflows. */
    @Test
    void fitGrowsOneRowAtATime() {
        int previous = TerminalLayout.of(TerminalSize.FIT, 240, false).itemRows();
        for (int window = 241; window <= 900; window++) {
            int rows = TerminalLayout.of(TerminalSize.FIT, window, false).itemRows();
            assertTrue(rows == previous || rows == previous + 1, "one row at a time at " + window);
            previous = rows;
        }
        assertEquals(6, TerminalLayout.of(TerminalSize.FIT, 240, false).itemRows());
        assertEquals(7, TerminalLayout.of(TerminalSize.FIT, 258, false).itemRows());
    }

    /** In a window lower than the base layout every size gives up rows, down to one row of items. */
    @Test
    void lowWindowsShrinkTheItemGrid() {
        TerminalLayout small = TerminalLayout.of(TerminalSize.SMALL, 200, false);
        assertTrue(small.height() <= 200);
        assertEquals(3, small.itemRows());
        TerminalLayout crafting = TerminalLayout.of(TerminalSize.FIT, 225, true);
        assertTrue(crafting.height() <= 225);
        assertEquals(1, crafting.itemRows(), "the crafting panel keeps its rows; the item grid gives them up");
        for (boolean panel : new boolean[]{false, true}) {
            assertEquals(TerminalLayout.MIN_ITEM_ROWS, TerminalLayout.of(TerminalSize.TALL, 40, panel).itemRows(),
                    "never fewer than one row of items");
        }
    }

    /**
     * The view filter popup sits inside the panel under the search row, its slots in one row inside the frame, in every
     * size.
     */
    @Test
    void filterPopupSitsInsideThePanel() {
        for (int extra : new int[]{0, 3, 20}) {
            TerminalLayout layout = new TerminalLayout(extra, false);
            assertTrue(layout.filterStripY() >= 24, "under the search row");
            assertTrue(layout.filterStripY() + TerminalLayout.FILTER_STRIP_HEIGHT < layout.height());
            for (int slot = 0; slot < TerminalLayout.FILTER_SLOTS; slot++) {
                assertTrue(layout.filterX(slot) >= TerminalLayout.FILTER_STRIP_X);
                assertTrue(layout.filterX(slot) + SLOT <= TerminalLayout.FILTER_STRIP_X
                        + TerminalLayout.FILTER_STRIP_WIDTH, "inside the frame");
                assertTrue(layout.filterY(slot) + SLOT <= layout.filterStripY() + TerminalLayout.FILTER_STRIP_HEIGHT);
            }
        }
    }

    @Test
    void requestButtonHasRoomForItsLabel() {
        TerminalLayout layout = new TerminalLayout(0, true);
        assertTrue(layout.requestWidth() >= 80, "room for \"Request missing\"");
    }

    /** The crafting section is a framed block with room above and below, and everything of it lies inside the frame. */
    @Test
    void craftingSectionHasItsOwnFrameWithSpacing() {
        for (int extra : new int[]{0, 3}) {
            TerminalLayout layout = new TerminalLayout(extra, true);
            int frameTop = layout.sectionY();
            int frameBottom = frameTop + TerminalLayout.SECTION_HEIGHT;
            assertTrue(frameTop - layout.panelY() >= 2, "room above the frame");
            assertTrue(layout.statusY() - frameBottom >= 4, "room below the frame, before the status line");
            // The title's text lies above every slot and button of the section.
            int titleBottom = layout.sectionTitleY() + TerminalLayout.SECTION_TITLE_HEIGHT;
            for (int[] box : boxes(layout)) {
                assertTrue(titleBottom <= box[1],
                        "the Crafting title clears the slots: " + titleBottom + " vs " + box[1]);
            }
            for (int[] box : boxes(layout)) {
                assertTrue(box[1] >= layout.sectionContentY() - 1, "under the section title");
                assertTrue(box[1] + box[3] <= frameBottom - 1, "inside the frame's bottom");
                assertTrue(box[0] >= TerminalLayout.SECTION_X + 1, "inside the frame's left");
                assertTrue(box[0] + box[2] <= TerminalLayout.SECTION_X + TerminalLayout.SECTION_WIDTH - 1,
                        "inside the frame's right");
            }
        }
    }

    /**
     * The pattern panel's slots and buttons stay inside the panel's four rows and never overlap (B09 item 30), with the
     * processing grid's sixteen inputs and its scroll bar.
     */
    @Test
    void patternPanelFitsBetweenItemGridAndStatusLine() {
        for (int extra : new int[]{0, 3}) {
            TerminalLayout layout = new TerminalLayout(extra, true);
            int top = layout.panelY();
            int[][] boxes = patternBoxes(layout);
            for (int i = 0; i < boxes.length; i++) {
                int[] box = boxes[i];
                assertTrue(box[1] >= top, "below the item grid: " + i);
                assertTrue(box[1] + box[3] <= layout.statusY() - 2, "above the status line: " + i);
                assertTrue(box[0] >= TerminalLayout.GRID_X - 1, "inside the left edge: " + i);
                assertTrue(box[0] + box[2] <= TerminalLayout.WIDTH - 7, "inside the right edge: " + i);
                for (int j = i + 1; j < boxes.length; j++) {
                    assertTrue(!overlap(box, boxes[j]), "boxes " + i + " and " + j + " overlap");
                }
            }
        }
    }

    /**
     * The pattern panel's sixteen input and three output slot frames, the input scroll bar, four mode tabs, two
     * toggles, clear, encode, x2, /2 and the three advanced buttons as {x, y, width, height}.
     */
    private static int[][] patternBoxes(TerminalLayout layout) {
        List<int[]> boxes = new ArrayList<>();
        int columns = TerminalLayout.PATTERN_INPUT_COLUMNS;
        for (int cell = 0; cell < TerminalLayout.PATTERN_INPUTS_SHOWN; cell++) {
            boxes.add(
                    new int[]{layout.inputX(cell, columns) - 1, layout.inputY(cell, columns) - 1, SLOT + 2, SLOT + 2});
        }
        for (int output = 0; output < 3; output++) {
            boxes.add(new int[]{layout.outputX() - 1, layout.outputY(output) - 1, SLOT + 2, SLOT + 2});
        }
        boxes.add(new int[]{TerminalLayout.PATTERN_SCROLL_X, layout.patternScrollY(),
                TerminalLayout.PATTERN_SCROLL_WIDTH, layout.patternScrollHeight()});
        for (int tab = 0; tab < 4; tab++) {
            boxes.add(new int[]{layout.modeX(tab), layout.modeY(tab), TerminalLayout.BUTTON, TerminalLayout.BUTTON});
        }
        for (int toggle = 0; toggle < 2; toggle++) {
            boxes.add(
                    new int[]{layout.toggleX(toggle), layout.toggleY(), TerminalLayout.BUTTON, TerminalLayout.BUTTON});
        }
        boxes.add(new int[]{layout.patternClearX(), layout.patternClearY(), TerminalLayout.BUTTON,
                TerminalLayout.BUTTON});
        boxes.add(new int[]{TerminalLayout.ENCODE_X, layout.encodeY(), TerminalLayout.ENCODE_WIDTH,
                TerminalLayout.BUTTON});
        boxes.add(new int[]{layout.scaleX(true), layout.scaleY(), TerminalLayout.SCALE_WIDTH,
                TerminalLayout.SCALE_HEIGHT});
        boxes.add(new int[]{layout.scaleX(false), layout.scaleY(), TerminalLayout.SCALE_WIDTH,
                TerminalLayout.SCALE_HEIGHT});
        for (int index = 0; index < 3; index++) {
            boxes.add(new int[]{layout.editX(index), layout.editY(), TerminalLayout.BUTTON, TerminalLayout.BUTTON});
        }
        return boxes.toArray(new int[0][]);
    }

    /** Every slot frame (one pixel round the item) and button of the panel as {x, y, width, height}. */
    private static int[][] boxes(TerminalLayout layout) {
        int[][] boxes = new int[13][];
        for (int cell = 0; cell < 9; cell++) {
            boxes[cell] = new int[]{layout.cellX(cell) - 1, layout.cellY(cell) - 1, SLOT + 2, SLOT + 2};
        }
        boxes[9] = new int[]{layout.resultX() - 1, layout.resultY() - 1, SLOT + 2, SLOT + 2};
        boxes[10] = new int[]{layout.clearX(), layout.clearY(), TerminalLayout.BUTTON, TerminalLayout.BUTTON};
        boxes[11] = new int[]{layout.arrowX(), layout.arrowY(), TerminalLayout.ARROW_WIDTH,
                TerminalLayout.ARROW_HEIGHT};
        boxes[12] = new int[]{layout.requestX(), layout.requestY(), layout.requestWidth(), TerminalLayout.BUTTON};
        return boxes;
    }

    private static boolean overlap(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }
}
