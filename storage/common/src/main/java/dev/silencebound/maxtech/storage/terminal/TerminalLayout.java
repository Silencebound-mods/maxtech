package dev.silencebound.maxtech.storage.terminal;

/**
 * Where the terminal GUI puts things, in GUI pixels from the panel's top left: the item grid, the crafting or pattern
 * terminal's panel under it, the status line and the player's inventory. Either panel takes the place of the item
 * grid's last {@link #PANEL_ROWS} rows, so those terminals are as high as a plain one and their base layout fits a 240
 * high window; a taller {@link TerminalSize} adds rows to the item grid only ({@link #extraRows}). The view filter
 * slots ({@link #filterX}) sit in a strip left of the panel, level with its bottom and under the saved search tabs.
 * Slot positions are an item's top left, one pixel inside its 18 x 18 cell.
 *
 * <p>
 * The pattern panel, left to right: the four mode tabs two by two with Substitutions and Advanced under them, a four by
 * four grid of inputs (the tables use its top left three by three) with its scroll bar, the clear button over the
 * encode arrow with x2 and /2 under it and the advanced panel's face, returned and tag buttons in the fourth row, and
 * the three outputs.
 *
 * @param extraRows
 *            rows a taller size adds (0 in the base layout; below 0 only in a window lower than the base layout)
 * @param panel
 *            whether a crafting or pattern panel is shown
 */
public record TerminalLayout(int extraRows, boolean panel) {
    public static final int WIDTH = 186;
    /** The hotbar ends 8 above the bottom edge, like vanilla's, so the base layout fits a 240 high window. */
    public static final int BASE_HEIGHT = 240;
    public static final int GRID_X = 8;
    public static final int GRID_Y = 24;
    public static final int COLUMNS = 9;
    public static final int BASE_ROWS = 6;
    public static final int CELL = 18;
    /**
     * Item grid rows the crafting or pattern panel takes. The crafting panel is an inset section with a title, so it
     * takes four rows; the pattern panel fills the same four rows.
     */
    public static final int PANEL_ROWS = 4;
    /** The crafting section's frame: gap above it, the title's height and the frame's height. */
    public static final int SECTION_TOP = 3;
    /** The title row: the label sits {@link #SECTION_TITLE_TEXT} down, {@link #SECTION_TITLE_HEIGHT} high. */
    public static final int SECTION_TITLE = 13;
    public static final int SECTION_TITLE_TEXT = 3;
    public static final int SECTION_TITLE_HEIGHT = 8;
    public static final int SECTION_HEIGHT = SECTION_TITLE + 3 * 18 + 2;
    /** The section's frame, 6 px in from the panel's edges, and the padding inside it. */
    public static final int SECTION_X = 6;
    public static final int SECTION_WIDTH = WIDTH - 2 * SECTION_X;
    public static final int SECTION_PAD = 4;
    public static final int INVENTORY_X = 12;
    public static final int BASE_INVENTORY_Y = 158;
    /** Size of the panel's buttons (Accent's button height). */
    public static final int BUTTON = 16;
    public static final int ARROW_WIDTH = 24;
    public static final int ARROW_HEIGHT = 6;
    /** Columns and rows of the pattern panel's input grid: 16 inputs show at a time, the rest scroll. */
    public static final int PATTERN_INPUT_COLUMNS = 4;
    public static final int PATTERN_INPUT_ROWS = 4;
    public static final int PATTERN_INPUTS_SHOWN = PATTERN_INPUT_COLUMNS * PATTERN_INPUT_ROWS;
    /** The x of the pattern panel's first input, right of the mode tabs. */
    public static final int PATTERN_INPUT_X = GRID_X + 2 * CELL + 1;
    /** The input grid's scroll bar, right against its slot frames. */
    public static final int PATTERN_SCROLL_X = PATTERN_INPUT_X - 1 + PATTERN_INPUT_COLUMNS * CELL + 1;
    public static final int PATTERN_SCROLL_WIDTH = 5;
    /** The pattern panel's encode arrow and the x2 and /2 buttons under it. */
    public static final int ENCODE_X = PATTERN_SCROLL_X + PATTERN_SCROLL_WIDTH + 2;
    public static final int ENCODE_WIDTH = 34;
    public static final int SCALE_WIDTH = 16;
    public static final int SCALE_HEIGHT = 12;
    public static final int PATTERN_OUTPUT_X = ENCODE_X + ENCODE_WIDTH + 3;

    /** Rows {@link TerminalSize#MEDIUM} adds to the base layout, when the window has room for them. */
    public static final int MEDIUM_EXTRA_ROWS = 3;
    /** Rows {@link TerminalSize#TALL} adds: the same step again. */
    public static final int TALL_EXTRA_ROWS = 2 * MEDIUM_EXTRA_ROWS;
    /** Fewest item grid rows any size keeps, even in a window lower than the base layout. */
    public static final int MIN_ITEM_ROWS = 1;
    /** View filter slots a terminal block or part has (B09 item 24). */
    public static final int FILTER_SLOTS = 4;
    /**
     * The view filter popup, opened from the rail's Filters row: a title and one row of slots in a frame, at the
     * panel's left edge (right of the rail) under the search row. Panel-relative.
     */
    public static final int FILTER_STRIP_X = 0;
    public static final int FILTER_STRIP_Y = 24;
    public static final int FILTER_TITLE = 11;
    public static final int FILTER_STRIP_WIDTH = FILTER_SLOTS * CELL + 8;
    public static final int FILTER_STRIP_HEIGHT = FILTER_TITLE + CELL + 8;

    /** The layout for {@code size} in a window {@code windowHeight} GUI pixels high. */
    public static TerminalLayout of(TerminalSize size, int windowHeight, boolean panel) {
        return new TerminalLayout(extraRows(size, windowHeight, panel), panel);
    }

    /**
     * The rows {@code size} adds to the base layout in a window {@code windowHeight} high, so the panel is never taller
     * than the window: small none, medium {@link #MEDIUM_EXTRA_ROWS}, tall {@link #TALL_EXTRA_ROWS}, fit every row that
     * fits; fewer when the window has no room for them, and fewer than none when even the base layout is too tall, down
     * to {@link #MIN_ITEM_ROWS} rows of items (only then can the panel be taller than the window).
     */
    public static int extraRows(TerminalSize size, int windowHeight, boolean panel) {
        int fit = Math.floorDiv(windowHeight - BASE_HEIGHT, CELL);
        int wanted = switch (size) {
            case SMALL -> 0;
            case MEDIUM -> MEDIUM_EXTRA_ROWS;
            case TALL -> TALL_EXTRA_ROWS;
            case FIT -> fit;
        };
        int least = MIN_ITEM_ROWS - BASE_ROWS + (panel ? PANEL_ROWS : 0);
        return Math.max(least, Math.min(wanted, fit));
    }

    /** The x of view filter slot {@code slot}, in the popup's row. */
    public int filterX(int slot) {
        return FILTER_STRIP_X + 5 + slot * CELL;
    }

    /** The y of the view filter slots, under the popup's title. */
    public int filterY(int slot) {
        return filterStripY() + FILTER_TITLE + 4;
    }

    /** The top of the view filter popup. */
    public int filterStripY() {
        return FILTER_STRIP_Y;
    }

    /** Rows of the item grid. */
    public int itemRows() {
        return BASE_ROWS + extraRows - (panel ? PANEL_ROWS : 0);
    }

    /** The panel's height. */
    public int height() {
        return BASE_HEIGHT + extraRows * CELL;
    }

    /** The y of the status line, under the item grid and the crafting panel. */
    public int statusY() {
        return GRID_Y + (BASE_ROWS + extraRows) * CELL + 4;
    }

    /** The y of the player's inventory. */
    public int inventoryY() {
        return BASE_INVENTORY_Y + extraRows * CELL;
    }

    /** The top of the crafting panel: the end of the item grid. */
    public int panelY() {
        return GRID_Y + itemRows() * CELL;
    }

    /** The top of the crafting section's content, under its title. */
    public int sectionContentY() {
        return panelY() + SECTION_TOP + SECTION_TITLE;
    }

    /** The y of the crafting section's title text. */
    public int sectionTitleY() {
        return sectionY() + SECTION_TITLE_TEXT;
    }

    /** The y of the crafting section's frame. */
    public int sectionY() {
        return panelY() + SECTION_TOP;
    }

    /** The x of the clear button, left of the crafting grid. */
    public int clearX() {
        return SECTION_X + SECTION_PAD;
    }

    public int clearY() {
        return sectionContentY() + 1;
    }

    /** The x of crafting grid cell {@code cell} (0 to 8, row by row). */
    public int cellX(int cell) {
        return clearX() + CELL + 1 + cell % 3 * CELL;
    }

    public int cellY(int cell) {
        return sectionContentY() + 1 + cell / 3 * CELL;
    }

    /** The x of the arrow between the grid and the result. */
    public int arrowX() {
        return cellX(2) + CELL + 5;
    }

    public int arrowY() {
        return cellY(3) + 6;
    }

    public int resultX() {
        return arrowX() + ARROW_WIDTH + 7;
    }

    public int resultY() {
        return cellY(3);
    }

    /** The x of the request button, under the arrow and the result. */
    public int requestX() {
        return arrowX();
    }

    public int requestY() {
        return sectionContentY() + 3 * CELL - BUTTON;
    }

    /** The room the request button has up to the panel's right edge. */
    public int requestWidth() {
        return SECTION_X + SECTION_WIDTH - SECTION_PAD - requestX();
    }

    /** The top of the pattern panel's four rows: an item's top in the first. */
    private int patternTop() {
        return panelY() + 1;
    }

    /** The x of pattern mode tab {@code tab} (crafting, processing, stonecutting, smithing), two by two. */
    public int modeX(int tab) {
        return GRID_X + tab % 2 * CELL;
    }

    public int modeY(int tab) {
        return patternTop() + tab / 2 * CELL;
    }

    /** The x of the pattern panel's toggle {@code toggle} under the mode tabs: 0 Substitutions, 1 Advanced. */
    public int toggleX(int toggle) {
        return GRID_X + toggle * CELL;
    }

    public int toggleY() {
        return patternTop() + 2 * CELL;
    }

    /**
     * The x of input grid cell {@code cell} (0 to {@link #PATTERN_INPUTS_SHOWN} - 1, row by row) with {@code columns}
     * columns: four for processing, three for the tables.
     */
    public int inputX(int cell, int columns) {
        return PATTERN_INPUT_X + cell % columns * CELL;
    }

    public int inputY(int cell, int columns) {
        return patternTop() + cell / columns * CELL;
    }

    /** The x of the pattern panel's outputs, down a column. */
    public int outputX() {
        return PATTERN_OUTPUT_X;
    }

    /** The y of output {@code index}. */
    public int outputY(int index) {
        return patternTop() + index * CELL;
    }

    /** The top of the input grid's scroll bar, level with the slot frames. */
    public int patternScrollY() {
        return patternTop() - 1;
    }

    /** The input grid's scroll bar's height: the four rows' frames. */
    public int patternScrollHeight() {
        return PATTERN_INPUT_ROWS * CELL;
    }

    /** The x of the pattern panel's clear button, centred over the encode arrow. */
    public int patternClearX() {
        return ENCODE_X + (ENCODE_WIDTH - BUTTON) / 2;
    }

    public int patternClearY() {
        return patternTop();
    }

    /** The y of the encode arrow, level with the middle row of inputs. */
    public int encodeY() {
        return patternTop() + CELL;
    }

    /** The x of the x2 ({@code multiply}) or /2 button under the encode arrow. */
    public int scaleX(boolean multiply) {
        return multiply ? ENCODE_X : ENCODE_X + ENCODE_WIDTH - SCALE_WIDTH;
    }

    public int scaleY() {
        return patternTop() + 2 + 2 * CELL;
    }

    /** The x of the advanced panel's button {@code index} (0 face, 1 returned, 2 tag), in the fourth row. */
    public int editX(int index) {
        return ENCODE_X + index * CELL;
    }

    /** The y of the advanced panel's buttons, in the fourth row under x2 and /2. */
    public int editY() {
        return patternTop() + 3 * CELL;
    }
}
