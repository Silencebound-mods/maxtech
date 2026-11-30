package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.storage.display.template.LayoutScript;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a layout script's widgets go ({@link LayoutScript}): every widget gets a rectangle in script units, a fixed
 * {@link #WIDTH} wide surface and as tall as its rows need; the painter scales the surface to the screen. Rows split
 * the width equally between their widgets (an icon keeps its own small square), columns split it into equal columns
 * with the next row of columns under the last. Pure; made once per script, not per frame.
 */
public final class ScriptLayout {
    /** The surface's width in script units. */
    public static final int WIDTH = 160;
    /** Room between widgets side by side, and between rows. */
    public static final int GAP = 4;
    public static final int ROW_GAP = 2;
    /** One text line's height. */
    public static final int LINE = 10;
    /** A lone icon's square. */
    public static final int ICON = 10;
    /** A grid item's width (icon and count), and its height. */
    public static final int GRID_ITEM = 38;
    public static final int GRID_HEIGHT = 12;
    /** Rows a blockers or steps widget shows under its header line. */
    public static final int JOB_ROWS = 4;

    /** A widget's rectangle, from the surface's top left. */
    public record Cell(LayoutScript.Element element, int x, int y, int w, int h) {
    }

    /** All cells and the surface's height. */
    public record Result(List<Cell> cells, int height) {
        public Result {
            cells = List.copyOf(cells);
        }
    }

    private ScriptLayout() {
    }

    /** How tall {@code element} is when it is {@code width} units wide. */
    public static int height(LayoutScript.Element element, int width) {
        int n = element.args().size();
        return switch (element.kind()) {
            case TEXT, TICKER, BAR, LIGHT -> LINE;
            case ICON -> ICON;
            case ETA -> 14;
            case BIG -> 26;
            case PROGRESS -> 22;
            case SPARKLINE, HISTOGRAM -> 26;
            case GAUGE, RING -> 40;
            case STACKED -> 14;
            case GRID -> GRID_HEIGHT * Math.ceilDiv(Math.max(1, n), perRow(width));
            case TABLE -> LINE * Math.max(1, n);
            case BLOCKERS, STEPS -> LINE * (1 + JOB_ROWS);
        };
    }

    /** How many grid items fit {@code width} units. */
    public static int perRow(int width) {
        return Math.max(1, width / GRID_ITEM);
    }

    /** Places the blocks of {@code script} one under the other. */
    public static Result place(LayoutScript script) {
        List<Cell> cells = new ArrayList<>();
        int y = 0;
        for (LayoutScript.Block block : script.blocks()) {
            if (y > 0) {
                y += ROW_GAP;
            }
            if (block instanceof LayoutScript.Columns columns) {
                y = columns(columns, cells, y);
            } else {
                y += row(block.elements(), cells, y);
            }
        }
        return new Result(cells, y);
    }

    /** A row at {@code y}; its height. */
    private static int row(List<LayoutScript.Element> elements, List<Cell> cells, int y) {
        int fixed = 0;
        int shared = 0;
        for (LayoutScript.Element element : elements) {
            if (element.kind().fixedWidth()) {
                fixed += ICON;
            } else {
                shared++;
            }
        }
        int free = WIDTH - GAP * (elements.size() - 1) - fixed;
        int each = shared == 0 ? 0 : free / shared;
        int x = 0;
        int height = 0;
        List<Cell> row = new ArrayList<>(elements.size());
        for (LayoutScript.Element element : elements) {
            int w = element.kind().fixedWidth() ? ICON : each;
            int h = height(element, w);
            row.add(new Cell(element, x, y, w, h));
            x += w + GAP;
            height = Math.max(height, h);
        }
        cells.addAll(row);
        return height;
    }

    /** A columns block at {@code y}; the y under it. */
    private static int columns(LayoutScript.Columns block, List<Cell> cells, int y) {
        int n = block.count();
        int w = (WIDTH - GAP * (n - 1)) / n;
        List<LayoutScript.Element> elements = block.elements();
        for (int from = 0; from < elements.size(); from += n) {
            int height = 0;
            int to = Math.min(elements.size(), from + n);
            for (int i = from; i < to; i++) {
                height = Math.max(height, height(elements.get(i), w));
            }
            for (int i = from; i < to; i++) {
                cells.add(new Cell(elements.get(i), (i - from) * (w + GAP), y, w, height));
            }
            y += height + (to < elements.size() ? ROW_GAP : 0);
        }
        return y;
    }
}
