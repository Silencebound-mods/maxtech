package dev.silencebound.maxtech.lib.api.client.gui.tab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import dev.silencebound.maxtech.lib.api.menu.UpgradeSlot;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import org.junit.jupiter.api.Test;

/**
 * The side tab column's rules with a mod's own tab set: the declared order whatever order the tabs were added in, only
 * the tabs present with no gaps, which tab carries the column's badge, when the screen must lay out again, and the
 * upgrade slots' place, which must match where {@link SideTabs} opens a flyout on the right.
 */
class TabColumnTest {
    private static final SideTabs.Host HOST = SideTabs.host(widget -> {
    }, widget -> {
    });

    /** A flyout with or without content, and a signature a test can change. */
    private static final class Fixed implements SideTabs.Flyout {
        boolean content = true;
        int signature;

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

        @Override
        public int signature() {
            return signature;
        }
    }

    /** A slot that holds a card whenever {@code card} is set, without needing the game's item registry. */
    private static final class CardSlot extends Slot {
        boolean card;

        CardSlot() {
            super(unusedContainer(), 0, 0, 0);
        }

        @Override
        public boolean hasItem() {
            return card;
        }

        /** A container nothing may call: ItemStack cannot initialise without the game's bootstrap. */
        private static Container unusedContainer() {
            return (Container) Proxy.newProxyInstance(Container.class.getClassLoader(), new Class<?>[]{Container.class},
                    (proxy, method, args) -> {
                        throw new UnsupportedOperationException(method.getName());
                    });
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

        void layout() {
            column.layout(0, 0, 176, 166, 1000, 1000, HOST);
        }
    }

    private static TabColumn.Entry upgradesTab(TabColumn column, List<Slot> slots, UpgradeSlot.Shown flag) {
        return column.upgrades(0, Icon.swatch(0, 8, 8), Component.literal("Upgrades"), slots, flag, null, () -> 0);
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
    void theLaidOutColumnHasOneTabPerShownTabAndNoGap() {
        Machine m = new Machine();
        m.sidesShown = false;
        m.labelFlyout.content = false;
        m.layout();
        assertEquals(3 * SideTabs.TAB + SideTabs.SPACING * 2, m.column.areas().get(0).getHeight(),
                "two tabs and the screen settings tab");
        m.column.open(m.sides);
        assertNull(m.column.openTab(), "a hidden tab cannot open");
        m.column.open(m.machine);
        assertSame(m.machine, m.column.openTab());
        // The open tab is the shown list's index 1 (hologram, machine): the flyout follows the shown order.
        assertEquals(2, m.column.areas().size());
    }

    @Test
    void aColumnWithoutTabsHoldsOnlyTheScreenSettingsTab() {
        TabColumn column = new TabColumn();
        column.layout(50, 20, 176, 166, 1000, 1000, HOST);
        assertEquals(1, column.areas().size());
        assertEquals(SideTabs.TAB, column.areas().get(0).getHeight());
        assertTrue(column.contains(50 + 176 + SideTabs.GAP + 1, 20 + SideTabs.TOP + 1));
        assertEquals(List.of(), column.shownNow(), "declared tabs only; the settings tab is added at layout");
    }

    @Test
    void theOpenFlyoutNeverOverlapsTheTabColumn() {
        int[] screens = {200, 240, 280, 320, 400, 1000};
        for (int screen : screens) {
            Machine m = new Machine();
            m.column.layout((screen - 176) / 2, 20, 176, 166, screen, 300, HOST);
            for (TabColumn.Entry entry : m.column.entries()) {
                m.column.open(entry);
                if (m.column.openTab() == null) {
                    continue;
                }
                List<net.minecraft.client.renderer.Rect2i> areas = m.column.areas();
                assertEquals(2, areas.size(), "column and flyout on a " + screen + " wide window");
                net.minecraft.client.renderer.Rect2i column = areas.get(0);
                net.minecraft.client.renderer.Rect2i flyout = areas.get(1);
                assertTrue(
                        flyout.getX() >= column.getX() + column.getWidth()
                                || flyout.getX() + flyout.getWidth() <= column.getX(),
                        "flyout x " + flyout.getX() + " overlaps the column at " + column.getX() + " on " + screen);
                assertTrue(flyout.getX() >= 0 && flyout.getX() + flyout.getWidth() <= screen, "on the window");
            }
        }
    }

    @Test
    void theAreasCoverTheColumnAndTheOpenFlyout() {
        Machine m = new Machine();
        m.column.layout(100, 20, 176, 166, 1000, 300, HOST);
        List<net.minecraft.client.renderer.Rect2i> closed = m.column.areas();
        assertEquals(1, closed.size());
        assertEquals(100 + 176 + SideTabs.GAP, closed.get(0).getX());
        m.column.open(m.machine);
        List<net.minecraft.client.renderer.Rect2i> open = m.column.areas();
        assertEquals(2, open.size());
        assertEquals(closed.get(0).getX() + SideTabs.TAB + SideTabs.GAP, open.get(1).getX(), "after the icons");
        assertTrue(m.column.contains(open.get(1).getX() + 1, open.get(1).getY() + 1));
    }

    @Test
    void layoutKeepsTheOpenTabOnlyWhileItStillShows() {
        Machine m = new Machine();
        m.layout();
        m.column.open(m.sides);
        m.labelFlyout.content = false;
        m.layout();
        assertSame(m.sides, m.column.openTab());
        m.sidesShown = false;
        m.layout();
        assertNull(m.column.openTab());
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
    void tickAsksForALayoutOnlyWhenTheTabsOrASignatureChange() {
        TabColumn column = new TabColumn();
        Fixed flyout = new Fixed();
        column.tab(0, Icon.swatch(0, 8, 8), Component.literal("a"), flyout);
        assertFalse(column.tick(), "nothing laid out yet");
        column.layout(0, 0, 176, 166, 1000, 1000, HOST);
        assertFalse(column.tick(), "unchanged");
        flyout.signature = 7;
        assertTrue(column.tick(), "signature changed");
        column.layout(0, 0, 176, 166, 1000, 1000, HOST);
        assertFalse(column.tick(), "layout takes the new signature");
        flyout.content = false;
        assertTrue(column.tick(), "tab shown changed");
        column.layout(0, 0, 176, 166, 1000, 1000, HOST);
        assertFalse(column.tick());
        column.tab(1, Icon.swatch(0, 8, 8), Component.literal("b"), new Fixed());
        assertTrue(column.tick(), "a tab was declared after the layout");
    }

    @Test
    void aChangeInTheLastOfSixtyFourTabsStillTriggersALayout() {
        TabColumn column = new TabColumn();
        Fixed last = new Fixed();
        for (int i = 0; i < TabColumn.MAX_TABS - 1; i++) {
            column.tab(i, Icon.swatch(0, 8, 8), Component.literal("t"), new Fixed());
        }
        column.tab(99, Icon.swatch(0, 8, 8), Component.literal("t"), last);
        column.layout(0, 0, 176, 166, 1000, 1000, HOST);
        assertFalse(column.tick());
        last.content = false;
        assertTrue(column.tick());
    }

    @Test
    void moreThanSixtyFourTabsAreRejected() {
        TabColumn column = new TabColumn();
        for (int i = 0; i < TabColumn.MAX_TABS; i++) {
            column.tab(i, Icon.swatch(0, 8, 8), Component.literal("t"), new Fixed());
        }
        assertThrows(IllegalStateException.class,
                () -> column.tab(99, Icon.swatch(0, 8, 8), Component.literal("t"), new Fixed()));
    }

    @Test
    void theUpgradesTabShowsWithSlotsAndItsDotFollowsTheCards() {
        TabColumn none = new TabColumn();
        TabColumn.Entry empty = upgradesTab(none, List.of(), new UpgradeSlot.Shown());
        assertFalse(empty.isShown(), "no slots, no tab");
        assertEquals(List.of(), none.shownNow());

        TabColumn column = new TabColumn();
        CardSlot slot = new CardSlot();
        TabColumn.Entry entry = upgradesTab(column, List.of(slot), new UpgradeSlot.Shown());
        assertTrue(entry.isShown());
        assertEquals(List.of(entry), column.shownNow());
        assertFalse(entry.isChanged(), "no card, no dot");
        slot.card = true;
        assertTrue(entry.isChanged(), "a card in a slot");
    }

    @Test
    void theUpgradeSlotsShowOnlyWhileTheFlyoutOpensRightOfThePanel() {
        TabColumn column = new TabColumn();
        UpgradeSlot.Shown flag = new UpgradeSlot.Shown();
        TabColumn.Entry entry = upgradesTab(column, List.of(new CardSlot(), new CardSlot()), flag);
        column.layout(100, 20, 176, 166, 1000, 1000, HOST);
        column.frame();
        assertFalse(flag.getAsBoolean(), "closed");
        column.open(entry);
        column.frame();
        assertTrue(flag.getAsBoolean(), "open on the right");
        column.layout(100, 20, 176, 166, 1000, 1000, HOST);
        column.frame();
        assertTrue(flag.getAsBoolean(), "still open after a layout");
    }

    @Test
    void theUpgradeSlotsHideWhenTheWindowHasNoRoomOnTheRight() {
        TabColumn column = new TabColumn();
        UpgradeSlot.Shown flag = new UpgradeSlot.Shown();
        TabColumn.Entry entry = upgradesTab(column, List.of(new CardSlot()), flag);
        column.layout(0, 0, 176, 166, 200, 166, HOST);
        column.open(entry);
        column.frame();
        assertFalse(flag.getAsBoolean());
    }

    @Test
    void theUpgradesFlyoutFitsRightOfA176PanelOnTheSmallestGui() {
        int width = 176;
        int left = (LayoutCheck.MIN_GUI_WIDTH - width) / 2;
        TabColumn column = new TabColumn();
        UpgradeSlot.Shown flag = new UpgradeSlot.Shown();
        TabColumn.Entry entry = upgradesTab(column,
                List.of(new CardSlot(), new CardSlot(), new CardSlot(), new CardSlot()), flag);
        column.layout(left, 20, width, 166, LayoutCheck.MIN_GUI_WIDTH, LayoutCheck.MIN_GUI_HEIGHT, HOST);
        column.open(entry);
        column.frame();
        assertTrue(flag.getAsBoolean(), "frame() finds the flyout beside the panel where SideTabs puts it");
    }

    /** The slot grid's constants, which the flyout's content position must match. */
    @Test
    void slotGridConstants() {
        int width = 176;
        SideTabs.Rect panel = new SideTabs.Rect(0, 0, width, 166);
        SideTabs.Rect box = SideTabs.flyout(panel, SideTabs.outerWidth(SideTabLayout.UPGRADES_MAX_WIDTH),
                SideTabs.outerHeight(40), 10_000, 10_000);
        assertEquals(panel.right() + SideTabs.GAP + SideTabs.TAB + SideTabs.GAP, box.x(), "flyout on the right");
        assertEquals(width + SideTabLayout.CONTENT_RIGHT_OF_PANEL, box.x() + SideTabs.PAD, "content x");
        assertEquals(SideTabLayout.CONTENT_TOP, box.y() + SideTabs.PAD + SideTabs.TITLE, "content y");
        assertEquals(width + SideTabLayout.CONTENT_RIGHT_OF_PANEL + 1, SideTabLayout.slotX(width, 0));
        assertEquals(SideTabLayout.slotX(width, 0) + 18, SideTabLayout.slotX(width, 1));
        assertEquals(SideTabLayout.slotX(width, 0), SideTabLayout.slotX(width, 2));
        assertEquals(SideTabLayout.slotY(0) + 18, SideTabLayout.slotY(2));
        assertEquals(2, SideTabLayout.rows(3));
        assertEquals(SideTabLayout.UPGRADES_MIN_WIDTH, SideTabLayout.upgradesWidth(10));
        assertEquals(SideTabLayout.UPGRADES_MAX_WIDTH, SideTabLayout.upgradesWidth(500));
        assertEquals(60, SideTabLayout.upgradesWidth(60));
    }
}
