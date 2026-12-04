package dev.silencebound.maxtech.lib.client.logic;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;

/**
 * Where the canvas's own controls sit inside its view: the zoom bar in the top right corner and the minimap in the
 * bottom right, and the minimap's arithmetic between canvas units and its pixels. Plain arithmetic, so the layout can
 * be checked with {@link LayoutCheck} in JUnit and the mapping tested without a screen.
 */
public final class CanvasOverlay {
    /** The room between the controls and the view's edge. */
    public static final int INSET = 4;
    public static final int BUTTON = 12;
    /** The fit button, a little wider for its label. */
    public static final int FIT_WIDTH = 20;
    /** The zoom readout between the minus and plus buttons. */
    public static final int READOUT = 28;
    public static final int GAP = 2;
    public static final int MAP_WIDTH = 84;
    public static final int MAP_HEIGHT = 54;
    /** The smallest view that shows the minimap at all (it must not cover the nodes of a small canvas). */
    public static final int MAP_MIN_WIDTH = 220;
    public static final int MAP_MIN_HEIGHT = 120;
    /** Zoom bar parts, left to right. */
    public static final int MINUS = 0;
    public static final int READ = 1;
    public static final int PLUS = 2;
    public static final int FIT = 3;
    private static final int[] WIDTHS = {BUTTON, READOUT, BUTTON, FIT_WIDTH};

    /** The selection and arrange tools, left to right in the bottom left corner. */
    public static final int TOOL_GROUP = 0;
    public static final int TOOL_LEFT = 1;
    public static final int TOOL_TOP = 2;
    public static final int TOOL_SPREAD_H = 3;
    public static final int TOOL_SPREAD_V = 4;
    public static final int TOOL_TIDY = 5;
    /** Makes the selection a sub-rule (canvas batch 2). */
    public static final int TOOL_SUBRULE = 6;
    /** Adds a sticky note (canvas batch 3). */
    public static final int TOOL_NOTE = 7;
    public static final int TOOLS = 8;
    public static final int TOOL_WIDTH = 14;
    /** The widest breadcrumb label shown, and the narrowest a breadcrumb part gets when the row is short of room. */
    public static final int CRUMB_TEXT = 96;
    public static final int CRUMB_MIN = 14;
    /** The room around a breadcrumb part's label. */
    public static final int CRUMB_PAD = 8;

    private CanvasOverlay() {
    }

    /** The zoom bar's total width. */
    public static int barWidth() {
        return BUTTON * 2 + READOUT + FIT_WIDTH + GAP * 3;
    }

    /** The zoom bar's part {@code part} in a view at ({@code x}, {@code y}) {@code width} wide. */
    public static LayoutCheck.Box bar(int x, int y, int width, int part) {
        int left = x + width - INSET - barWidth();
        for (int i = 0; i < part; i++) {
            left += WIDTHS[i] + GAP;
        }
        return new LayoutCheck.Box("zoom " + part, left, y + INSET, WIDTHS[part], BUTTON);
    }

    /** Tool {@code part} in a view at ({@code x}, {@code y}) {@code height} tall. */
    public static LayoutCheck.Box tool(int x, int y, int height, int part) {
        return new LayoutCheck.Box("tool " + part, x + INSET + part * (TOOL_WIDTH + GAP), y + height - INSET - BUTTON,
                TOOL_WIDTH, BUTTON);
    }

    /**
     * The breadcrumb parts in a view at ({@code x}, {@code y}) {@code width} wide, left to right from the top left
     * corner, for labels {@code labelWidths} pixels wide: each part as wide as its label (at most {@link #CRUMB_TEXT})
     * when the row fits before the zoom bar, else the parts share the room equally (never below {@link #CRUMB_MIN}),
     * the labels cut to fit. Kept clear of the zoom bar in any view {@link #MAP_MIN_WIDTH} wide or more for up to six
     * parts.
     */
    public static LayoutCheck.Box[] crumbs(int x, int y, int width, int[] labelWidths) {
        int n = labelWidths.length;
        LayoutCheck.Box[] out = new LayoutCheck.Box[n];
        if (n == 0) {
            return out;
        }
        int room = bar(x, y, width, MINUS).x() - GAP - (x + INSET) - GAP * (n - 1);
        int total = 0;
        for (int label : labelWidths) {
            total += Math.min(label, CRUMB_TEXT) + CRUMB_PAD;
        }
        int share = total <= room ? Integer.MAX_VALUE : Math.max(CRUMB_MIN, room / n);
        int left = x + INSET;
        for (int i = 0; i < n; i++) {
            int w = Math.min(Math.min(labelWidths[i], CRUMB_TEXT) + CRUMB_PAD, share);
            out[i] = new LayoutCheck.Box("crumb " + i, left, y + INSET, w, BUTTON);
            left += w + GAP;
        }
        return out;
    }

    /** A run's cell in the replay strip (canvas batch 3). */
    public static final int RUN_CELL = 6;
    /** The live cell after the runs, wide enough for its label. */
    public static final int LIVE_WIDTH = 32;

    /** Where the replay strip starts: after the tools in the bottom left corner of a view at {@code x}. */
    public static int stripLeft(int x) {
        return x + INSET + TOOLS * (TOOL_WIDTH + GAP) + GAP * 2;
    }

    /**
     * How many of {@code runs} cells the replay strip shows in a view at {@code x} when it must end before
     * {@code right}: as many as fit beside the live cell (the newest ones are shown).
     */
    public static int stripCells(int x, int right, int runs) {
        int room = right - stripLeft(x) - LIVE_WIDTH - GAP;
        return Math.clamp(Math.min(runs, room / (RUN_CELL + 1)), 0, runs);
    }

    /** Run cell {@code i} (oldest shown first) of the replay strip in a view at ({@code x}, {@code y}). */
    public static LayoutCheck.Box runCell(int x, int y, int height, int i) {
        return new LayoutCheck.Box("run " + i, stripLeft(x) + i * (RUN_CELL + 1), y + height - INSET - BUTTON, RUN_CELL,
                BUTTON);
    }

    /** The live cell after {@code cells} run cells of the replay strip. */
    public static LayoutCheck.Box liveCell(int x, int y, int height, int cells) {
        return new LayoutCheck.Box("live", stripLeft(x) + cells * (RUN_CELL + 1) + (cells > 0 ? GAP : 0),
                y + height - INSET - BUTTON, LIVE_WIDTH, BUTTON);
    }

    /** Whether a view this size has room for the minimap. */
    public static boolean roomForMap(int width, int height) {
        return width >= MAP_MIN_WIDTH && height >= MAP_MIN_HEIGHT;
    }

    /** The minimap in a view at ({@code x}, {@code y}) {@code width} by {@code height}. */
    public static LayoutCheck.Box map(int x, int y, int width, int height) {
        return new LayoutCheck.Box("minimap", x + width - INSET - MAP_WIDTH, y + height - INSET - MAP_HEIGHT, MAP_WIDTH,
                MAP_HEIGHT);
    }

    /**
     * How canvas units map onto the minimap: the canvas rectangle ({@code minX}, {@code minY}) to ({@code maxX},
     * {@code maxY}) is fitted into a box {@code width} by {@code height}, centred, keeping its proportions.
     *
     * @param scale
     *            minimap pixels per canvas unit
     * @param offsetX
     *            minimap x of canvas x {@code minX}
     * @param offsetY
     *            minimap y of canvas y {@code minY}
     */
    public record Map(double scale, double offsetX, double offsetY, int minX, int minY) {
        public static Map of(int width, int height, int minX, int minY, int maxX, int maxY) {
            double w = Math.max(1, maxX - minX);
            double h = Math.max(1, maxY - minY);
            double scale = Math.min(width / w, height / h);
            return new Map(scale, (width - w * scale) / 2, (height - h * scale) / 2, minX, minY);
        }

        /** The minimap x of canvas x {@code x}. */
        public double toMapX(double x) {
            return offsetX + (x - minX) * scale;
        }

        public double toMapY(double y) {
            return offsetY + (y - minY) * scale;
        }

        /** The canvas x at minimap x {@code x}. */
        public double toCanvasX(double x) {
            return (x - offsetX) / scale + minX;
        }

        public double toCanvasY(double y) {
            return (y - offsetY) / scale + minY;
        }
    }
}
