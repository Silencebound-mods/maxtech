package dev.silencebound.maxtech.lib.api.client.gui.tab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/**
 * The side tab column's rules with a mod's own tab set (owner decisions 2026-10-18 and 2026-12-08): the declared order
 * whatever order the tabs were added in, only the tabs present with no gaps, which tab carries the column's badge, and
 * the upgrade slots' place, which must match where {@link SideTabs} opens a flyout on the right.
 */
class TabColumnTest {
    /** A flyout with or without content. */
    private static final class Fixed implements SideTabs.Flyout {
        boolean content = true;

        @Override
        public int width() {
            return 50;
        }

        @Override
        public int height() {
            return 20;
        }

        @Override
        public void init(SideTabs.Rect content, Consumer<AbstractWidget> add) {
        }

        @Override
        public boolean hasContent() {
            return content;
        }
    }

    private static final class Machine {
        final TabColumn column = new TabColumn();
        boolean sidesShown = true;
        final Fixed labelFlyout = new Fixed();
        // Added out of order on purpose: the column orders by the declared order, not by the call order.
        final TabColumn.Entry label = tab(30, "Label", labelFlyout);
        final TabColumn.Entry hologram = tab(0, "Hologram", new Fixed());
        final TabColumn.Entry sides = tab(20, "Sides", new Fixed()).shown(() -> sidesShown);
        final TabColumn.Entry machine = tab(10, "Machine", new Fixed());

        TabColumn.Entry tab(int order, String title, SideTabs.Flyout flyout) {
            return column.tab(order, Icon.swatch(0xFF00FF00, 8, 8), Component.literal(title), flyout);
        }
    }

    @Test
    void tabsFollowTheDeclaredOrder() {
        Machine m = new Machine();
        assertEquals(List.of(m.hologram, m.machine, m.sides, m.label), m.column.shownNow());
    }

    @Test
    void tabsWithTheSameOrderKeepTheirDeclarationOrder() {
        TabColumn column = new TabColumn();
        TabColumn.Entry first = column.tab(5, Icon.swatch(0, 1, 1), Component.literal("a"), new Fixed());
        TabColumn.Entry second = column.tab(5, Icon.swatch(0, 1, 1), Component.literal("b"), new Fixed());
        assertEquals(List.of(first, second), column.shownNow());
    }

    @Test
    void onlyThePresentTabsShowWithoutGaps() {
        Machine m = new Machine();
        m.sidesShown = false;
        m.labelFlyout.content = false;
        assertEquals(List.of(m.hologram, m.machine), m.column.shownNow());
        m.sidesShown = true;
        assertEquals(List.of(m.hologram, m.machine, m.sides), m.column.shownNow());
        // The column has no gap for a missing tab: tab i sits right under tab i - 1.
        assertEquals(SideTabs.TAB + SideTabs.SPACING, SideTabs.tabY(10, 1) - SideTabs.tabY(10, 0));
    }

    @Test
    void theBadgeGoesOnThePreferredTabElseTheFirst() {
        Machine m = new Machine();
        m.column.badge(() -> null, m.sides);
        assertSame(m.sides, m.column.badgeTab(m.column.shownNow()));
        m.sidesShown = false;
        assertSame(m.hologram, m.column.badgeTab(m.column.shownNow()));
        assertNull(m.column.badgeTab(List.of()));
    }

    @Test
    void upgradeSlotsSitWhereARightFlyoutsContentStarts() {
        int width = 176;
        SideTabs.Rect panel = new SideTabs.Rect(0, 0, width, 166);
        SideTabs.Rect box = SideTabs.flyout(panel, SideTabs.outerWidth(SideTabLayout.UPGRADES_MAX_WIDTH),
                SideTabs.outerHeight(40), 10_000, 10_000);
        assertEquals(panel.right() + SideTabs.GAP + SideTabs.TAB + SideTabs.GAP, box.x(), "flyout on the right");
        assertEquals(box.x() + SideTabs.PAD, width + SideTabLayout.CONTENT_RIGHT_OF_PANEL, "content x");
        assertEquals(box.y() + SideTabs.PAD + SideTabs.TITLE, SideTabLayout.CONTENT_TOP, "content y");
        // Slot items sit one pixel inside their 18 px frame, two to a row.
        assertEquals(width + SideTabLayout.CONTENT_RIGHT_OF_PANEL + 1, SideTabLayout.slotX(width, 0));
        assertEquals(SideTabLayout.slotX(width, 0) + 18, SideTabLayout.slotX(width, 1));
        assertEquals(SideTabLayout.slotX(width, 0), SideTabLayout.slotX(width, 2));
        assertEquals(SideTabLayout.slotY(0) + 18, SideTabLayout.slotY(2));
        assertEquals(2, SideTabLayout.rows(3));
        assertEquals(SideTabLayout.UPGRADES_MIN_WIDTH, SideTabLayout.upgradesWidth(10));
        assertEquals(SideTabLayout.UPGRADES_MAX_WIDTH, SideTabLayout.upgradesWidth(500));
        assertEquals(60, SideTabLayout.upgradesWidth(60));
    }

    @Test
    void upgradesFlyoutFitsRightOfA176PanelOnTheSmallestGui() {
        int width = 176;
        int left = (LayoutCheck.MIN_GUI_WIDTH - width) / 2;
        SideTabs.Rect panel = new SideTabs.Rect(left, 20, width, 166);
        int room = LayoutCheck.MIN_GUI_WIDTH - (left + width + SideTabLayout.CONTENT_RIGHT_OF_PANEL) - SideTabs.PAD;
        int outer = SideTabs.outerWidth(SideTabLayout.upgradesWidth(room));
        SideTabs.Rect box = SideTabs.flyout(panel, outer, SideTabs.outerHeight(4 * 18), LayoutCheck.MIN_GUI_WIDTH,
                LayoutCheck.MIN_GUI_HEIGHT);
        assertEquals(panel.right() + SideTabs.GAP + SideTabs.TAB + SideTabs.GAP, box.x());
    }
}
