package dev.silencebound.maxtech.lib.api.menu;

/**
 * The side tab column's measures (owner decision 2026-10-18), for code on both sides: the client's
 * {@link dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs} draws with them, and a menu needs them to place the
 * slots an upgrades flyout shows, since a slot's position is fixed when the menu is made. A flyout opened on the right
 * has its content {@link #CONTENT_RIGHT_OF_PANEL} right of the panel and {@link #CONTENT_TOP} below its top. Pure
 * arithmetic; any thread.
 */
public final class SideTabLayout {
    /** A tab's edge length. */
    public static final int TAB = 18;
    /** Room between the panel's right edge and the tabs, and between the tabs and a flyout on the right. */
    public static final int GAP = 2;
    /** A flyout's padding around its content. */
    public static final int PAD = 6;
    /** A flyout's title strip above its content: the title line and the accent line under it. */
    public static final int TITLE = 14;
    /** The tab column's width with its gaps on both sides. */
    public static final int COLUMN = GAP + TAB + GAP;
    /** Where a right flyout's content starts, right of the panel's right edge. */
    public static final int CONTENT_RIGHT_OF_PANEL = COLUMN + PAD;
    /** Where a flyout's content starts, below the panel's top, when the flyout lines up with the panel. */
    public static final int CONTENT_TOP = PAD + TITLE;
    /** One slot cell in an upgrades flyout. */
    public static final int SLOT = 18;
    /** Slots per row in an upgrades flyout. */
    public static final int SLOTS_PER_ROW = 2;
    /**
     * The narrowest upgrades flyout content: one row of slots. Narrow enough that it opens on the right of a 176 wide
     * panel even on the smallest GUI (320 wide), so its slots always line up.
     */
    public static final int UPGRADES_MIN_WIDTH = SLOTS_PER_ROW * SLOT;
    /** The widest upgrades flyout content, when the window has the room: room for its note. */
    public static final int UPGRADES_MAX_WIDTH = 96;

    private SideTabLayout() {
    }

    /** The x of upgrade slot {@code index} on a panel {@code panelWidth} wide, relative to the panel's left edge. */
    public static int slotX(int panelWidth, int index) {
        return panelWidth + CONTENT_RIGHT_OF_PANEL + 1 + index % SLOTS_PER_ROW * SLOT;
    }

    /** The y of upgrade slot {@code index}, relative to the panel's top. */
    public static int slotY(int index) {
        return CONTENT_TOP + 1 + index / SLOTS_PER_ROW * SLOT;
    }

    /**
     * The upgrades flyout's content width for {@code room} pixels of content room right of the tabs: as wide as fits,
     * between {@link #UPGRADES_MIN_WIDTH} and {@link #UPGRADES_MAX_WIDTH}.
     */
    public static int upgradesWidth(int room) {
        return Math.clamp(room, UPGRADES_MIN_WIDTH, UPGRADES_MAX_WIDTH);
    }

    /** Rows of slots for {@code count} upgrade slots; 0 for none. */
    public static int rows(int count) {
        return (count + SLOTS_PER_ROW - 1) / SLOTS_PER_ROW;
    }
}
