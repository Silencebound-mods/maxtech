package dev.silencebound.maxtech.storage.terminal.encoding;

/**
 * Where the encoding terminal's screen puts things, from top to bottom, for a network grid of {@link #rows} rows: the
 * title and search, the grid, the encoding panel, the "Inventory" label, the player's inventory and the hotbar. The
 * grid shows as many rows as fit the screen's height, {@link #MIN_ROWS} to {@link #MAX_ROWS} (owner 2026-12-04, as
 * AE2's terminal size), so the window never leaves the screen. All y values are from the window's top; the menu's slots
 * take them on the client, the server keeps {@link #DEFAULT}. Pure arithmetic.
 *
 * @param rows
 *            the network grid's rows
 */
public record EncodingLayout(int rows) {
    public static final int MIN_ROWS = 2;
    public static final int MAX_ROWS = 5;
    public static final EncodingLayout DEFAULT = new EncodingLayout(MAX_ROWS);
    /** The window's width. */
    public static final int WIDTH = 190;
    public static final int CELL = 18;
    /** The network grid's top. */
    public static final int GRID_Y = 21;
    /** The encoding panel's height. */
    public static final int PANEL_HEIGHT = 75;
    /** Free rows kept above and below the window together, so it never touches the screen's edges. */
    static final int MARGIN = 4;
    /** The window's height without the grid's rows. */
    static final int FIXED_HEIGHT = GRID_Y + 2 + PANEL_HEIGHT + 2 + 10 + 3 * CELL + 2 + CELL + 3;

    /** The toolbar left of the window: its width, its gap to the window, its height and top. */
    public static final int TOOLBAR = 24;
    public static final int TOOLBAR_GAP = 2;
    public static final int TOOLBAR_HEIGHT = 82;
    public static final int TOOLBAR_Y = 8;
    /** A toolbar button's size and the first one's top. */
    public static final int TOOL_BUTTON_WIDTH = 18;
    public static final int TOOL_BUTTON_HEIGHT = 16;
    public static final int TOOL_BUTTONS_Y = 12;
    public static final int TOOL_BUTTONS = 4;
    /** A mode tab right of the window, overlapping its edge by one. */
    public static final int TAB_WIDTH = 22;
    public static final int TAB_HEIGHT = 16;
    public static final int TABS = 4;
    /** Save's left and width; the gear sits right of it, and the small tool buttons' size. */
    public static final int SAVE_X = 124;
    public static final int SAVE_WIDTH = 40;
    public static final int GEAR_X = SAVE_X + 43;
    public static final int TOOL = 14;
    /** The widest the "runs on" tag gets: from Save's left edge to the gear's right edge. */
    public static final int TAG_WIDTH = GEAR_X + TOOL - SAVE_X;
    /** The "More" popup's size and left; it opens right under Save. */
    public static final int MORE_WIDTH = 132;
    public static final int MORE_HEIGHT = 112;
    public static final int MORE_X = GEAR_X + TOOL - MORE_WIDTH;

    public EncodingLayout {
        rows = Math.clamp(rows, MIN_ROWS, MAX_ROWS);
    }

    /** The layout with the most rows that fit a screen {@code screenHeight} tall, at least {@link #MIN_ROWS}. */
    public static EncodingLayout fitting(int screenHeight) {
        return new EncodingLayout(Math.floorDiv(screenHeight - MARGIN - FIXED_HEIGHT, CELL));
    }

    /** The window's left on a screen {@code screenWidth} wide: the toolbar, window and tabs centred as one row. */
    public static int left(int screenWidth) {
        return (screenWidth - WIDTH - TOOLBAR - TOOLBAR_GAP - TAB_WIDTH + 1) / 2 + TOOLBAR + TOOLBAR_GAP;
    }

    /** The window's top on a screen {@code screenHeight} tall, as a container screen centres it. */
    public int top(int screenHeight) {
        return (screenHeight - height()) / 2;
    }

    /** The top of mode tab {@code tab}, level with the encoding panel. */
    public int tabY(int tab) {
        return panelY() + 2 + tab * 18;
    }

    /** The "More" popup's top: right under Save. */
    public int moreY() {
        return toolsY() + 16 + 2;
    }

    /** The window's height. */
    public int height() {
        return FIXED_HEIGHT + rows * CELL;
    }

    /** The encoding panel's top. */
    public int panelY() {
        return GRID_Y + rows * CELL + 2;
    }

    /** The top of the "Inventory" label. */
    public int inventoryLabelY() {
        return panelY() + PANEL_HEIGHT + 2;
    }

    /** The item corner of the player's inventory's first row. */
    public int inventoryY() {
        return inventoryLabelY() + 10;
    }

    /** The item corner of the hotbar. */
    public int hotbarY() {
        return inventoryY() + 3 * CELL + 2;
    }

    /** The item corner of the input grid's first cell. */
    public int inputY() {
        return panelY() + 20;
    }

    /** The item corner of a table mode's result, in the middle of its 26 x 26 well. */
    public int resultY() {
        return panelY() + 39;
    }

    /** The top of the panel's row of toggles, Save and the gear. */
    public int toolsY() {
        return panelY() + 3;
    }
}
