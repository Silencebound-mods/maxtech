package dev.silencebound.maxtech.lib.api.client.gui;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;

/**
 * A list of {@link Accent#ROW} high rows in a popover, under or over the widget that opened it: a dropdown's options, a
 * status line's details. At most {@link #MAX_ROWS} show; the wheel scrolls the rest and a thin bar shows where the view
 * is. The placement and hit math are static for JUnit. Client thread only.
 */
final class PopoverList implements Popover {
    /** The edge around the rows. */
    static final int EDGE = 1;
    /** The most rows that show at once; longer lists scroll (12 px rows: 96 px plus the edges). */
    static final int MAX_ROWS = 8;
    /** The scroll bar's width, inside the right edge. */
    static final int BAR = 2;

    /** What the list shows and does. */
    interface Rows {
        /** How many rows there are. */
        int count();

        /** Draws row {@code index} in the box. Must not allocate. */
        void draw(GuiGraphicsExtractor graphics, Font font, int index, int x, int y, int width, boolean hovered,
                int mouseX, int mouseY);

        /** Row {@code index} was clicked; returns whether the list stays open. */
        boolean pick(int index);
    }

    private final Rows rows;
    private final AccentTheme theme;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private int offset;

    private PopoverList(Rows rows, AccentTheme theme, int x, int y, int width, int height, int offset) {
        this.rows = rows;
        this.theme = theme;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.offset = offset;
    }

    /**
     * A list {@code width} wide for a widget at ({@code anchorX}, {@code anchorY}) {@code anchorHeight} tall on a
     * screen {@code screenWidth} by {@code screenHeight}, scrolled so row {@code show} is visible.
     */
    static PopoverList under(Rows rows, AccentTheme theme, int anchorX, int anchorY, int anchorHeight, int width,
            int screenWidth, int screenHeight, int show) {
        int count = rows.count();
        int height = height(count);
        return new PopoverList(rows, theme, left(anchorX, width, screenWidth),
                top(anchorY, anchorHeight, height, screenHeight), width, height, offsetShowing(show, count));
    }

    /** The list's height for {@code count} rows: at most {@link #MAX_ROWS} rows, and the edges. */
    static int height(int count) {
        return Math.min(Math.max(0, count), MAX_ROWS) * Accent.ROW + 2 * EDGE;
    }

    /**
     * The list's top: one pixel under the widget when it fits on the screen there, else one pixel over it, else as low
     * as it stays on the screen.
     */
    static int top(int anchorY, int anchorHeight, int height, int screenHeight) {
        int below = anchorY + anchorHeight + 1;
        if (below + height <= screenHeight) {
            return below;
        }
        int above = anchorY - 1 - height;
        return above >= 0 ? above : Math.max(0, screenHeight - height);
    }

    /** The list's left edge: the widget's, moved left as far as needed to stay on the screen. */
    static int left(int anchorX, int width, int screenWidth) {
        return Math.clamp(anchorX, 0, Math.max(0, screenWidth - width));
    }

    /** The first shown row that keeps row {@code index} of {@code count} in view: 0 while it is in the first page. */
    static int offsetShowing(int index, int count) {
        return Math.clamp(index - (MAX_ROWS - 1), 0, maxOffset(count));
    }

    /** The largest first shown row for {@code count} rows. */
    static int maxOffset(int count) {
        return Math.max(0, count - MAX_ROWS);
    }

    /** The first shown row after {@code scrollY} wheel notches (up is positive and scrolls back). */
    static int scrolled(int offset, int count, double scrollY) {
        return Math.clamp(offset - (long) Math.signum(scrollY), 0, maxOffset(count));
    }

    /**
     * The row at screen y {@code py} in a list whose top is {@code top}, scrolled to {@code offset}, of {@code count}
     * rows; -1 for the edges and below the last row.
     */
    static int rowAt(int top, int offset, int count, double py) {
        double inside = py - top - EDGE;
        if (inside < 0) {
            return -1;
        }
        int shown = (int) (inside / Accent.ROW);
        if (shown >= Math.min(count - offset, MAX_ROWS)) {
            return -1;
        }
        return offset + shown;
    }

    int x() {
        return x;
    }

    int y() {
        return y;
    }

    int offset() {
        return offset;
    }

    @Override
    public boolean contains(double px, double py) {
        return Accent.contains(x, y, width, height, px, py);
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        AccentTheme look = Accent.theme(theme);
        Palette palette = Accent.palette();
        int count = rows.count();
        offset = Math.min(offset, maxOffset(count));
        graphics.fill(x, y, x + width, y + height, look.accent());
        graphics.fill(x + EDGE, y + EDGE, x + width - EDGE, y + height - EDGE, palette.panel());
        boolean scrolls = count > MAX_ROWS;
        int rowWidth = width - 2 * EDGE - (scrolls ? BAR + 1 : 0);
        int hovered = contains(mouseX, mouseY) && mouseX < x + EDGE + rowWidth ? rowAt(y, offset, count, mouseY) : -1;
        int shown = Math.min(count - offset, MAX_ROWS);
        for (int i = 0; i < shown; i++) {
            int index = offset + i;
            int rowY = y + EDGE + i * Accent.ROW;
            if (index == hovered) {
                AccentRow.hover(graphics, x + EDGE, rowY, rowWidth, Accent.ROW);
            }
            rows.draw(graphics, font, index, x + EDGE, rowY, rowWidth, index == hovered, mouseX, mouseY);
        }
        if (scrolls) {
            ScrollBar.draw(graphics, x + width - EDGE - BAR, y + EDGE, BAR, height - 2 * EDGE, count, MAX_ROWS, offset,
                    false, theme);
        }
    }

    @Override
    public boolean click(double px, double py, int button) {
        int index = rowAt(y, offset, rows.count(), py);
        return index < 0 || rows.pick(index);
    }

    @Override
    public void scroll(double px, double py, double scrollY) {
        offset = scrolled(offset, rows.count(), scrollY);
    }
}
