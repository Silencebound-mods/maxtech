package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.storage.terminal.client.RailAvoidance.Area;
import org.junit.jupiter.api.Test;

/** The rail moves clear of another mod's overlay only when they touch, and stays where it is when it cannot. */
class RailAvoidanceTest {
    private static final int SCREEN = 278;
    private static final int GAP = LayoutCheck.MIN_GAP;

    @Test
    void sidebarInTheTopLeftPushesTheRailBelowIt() {
        Area sidebar = new Area(0, 0, 85, 34);
        assertEquals(34 + GAP, RailAvoidance.shifted(sidebar, 40, 10, 92, 100, SCREEN));
    }

    @Test
    void sidebarInTheBottomLeftPushesTheRailAboveIt() {
        Area sidebar = new Area(0, 244, 85, 34);
        assertEquals(244 - GAP - 100, RailAvoidance.shifted(sidebar, 40, 150, 92, 100, SCREEN));
    }

    @Test
    void sidebarLowInTheWindowWinsAboveEvenWhenThereIsRoomBelow() {
        Area sidebar = new Area(0, 150, 85, 34);
        assertEquals(150 - GAP - 50, RailAvoidance.shifted(sidebar, 40, 140, 92, 50, SCREEN));
    }

    @Test
    void noOverlapLeavesTheRail() {
        assertEquals(10, RailAvoidance.shifted(new Area(0, 0, 30, 34), 40, 10, 92, 100, SCREEN));
        assertEquals(10, RailAvoidance.shifted(new Area(300, 0, 85, 34), 40, 10, 92, 100, SCREEN));
        assertEquals(60, RailAvoidance.shifted(new Area(0, 0, 85, 34), 40, 60, 92, 100, SCREEN));
    }

    @Test
    void lessThanTheMinimumGapCountsAsTouching() {
        Area sidebar = new Area(0, 0, 40, 34);
        assertEquals(34 + GAP, RailAvoidance.shifted(sidebar, 40 + GAP - 1, 10, 92, 100, SCREEN));
    }

    @Test
    void unknownOrEmptyAreaLeavesTheRail() {
        assertEquals(10, RailAvoidance.shifted(null, 40, 10, 92, 100, SCREEN));
        assertEquals(10, RailAvoidance.shifted(new Area(0, 0, 0, 0), 40, 10, 92, 100, SCREEN));
    }

    @Test
    void railWaitsWhileTheAreaIsEmptyAndMovesOnceItIsKnown() {
        Area[] drawn = {new Area(0, 0, 0, 0)};
        RailAvoidance.register(() -> drawn[0]);
        assertEquals(true, RailAvoidance.waiting());
        assertEquals(10, RailAvoidance.railY(40, 10, 92, 100, SCREEN));
        drawn[0] = new Area(0, 0, 85, 34);
        assertEquals(false, RailAvoidance.waiting());
        assertEquals(34 + GAP, RailAvoidance.railY(40, 10, 92, 100, SCREEN));
    }

    @Test
    void railThatFitsNowhereElseStays() {
        assertEquals(10, RailAvoidance.shifted(new Area(0, 0, 85, 34), 40, 10, 92, 260, SCREEN));
    }
}
