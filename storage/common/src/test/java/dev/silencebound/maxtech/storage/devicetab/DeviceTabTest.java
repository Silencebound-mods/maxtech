package dev.silencebound.maxtech.storage.devicetab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import dev.silencebound.maxtech.storage.ioport.IoPortMenu;
import dev.silencebound.maxtech.storage.port.PortMenu;
import org.junit.jupiter.api.Test;

/**
 * Storage's device side tabs (B09 item 21b): the owner's fixed order, and the upgrades flyout of Storage's device
 * panels opening on the right where their slots sit. The column rules themselves are Lib's ({@code TabColumnTest}).
 */
class DeviceTabTest {
    @Test
    void tabsFollowTheOwnersOrder() {
        DeviceTab[] all = DeviceTab.values();
        assertEquals(DeviceTab.MODE, all[0]);
        for (int i = 1; i < all.length; i++) {
            assertTrue(all[i - 1].order() < all[i].order(), all[i - 1] + " before " + all[i]);
        }
        assertTrue(DeviceTab.PRIORITY.order() < DeviceTab.UPGRADES.order());
        assertTrue(DeviceTab.UPGRADES.order() < DeviceTab.LABEL.order());
        assertTrue(DeviceTab.LABEL.order() < DeviceTab.ACCESS.order());
    }

    @Test
    void upgradesFlyoutFitsRightOfTheDevicePanelsOnTheSmallestGui() {
        for (int width : new int[]{PortMenu.WIDTH, IoPortMenu.WIDTH}) {
            int left = (LayoutCheck.MIN_GUI_WIDTH - width) / 2;
            SideTabs.Rect panel = new SideTabs.Rect(left, 20, width, 166);
            int room = LayoutCheck.MIN_GUI_WIDTH - (left + width + SideTabLayout.CONTENT_RIGHT_OF_PANEL) - SideTabs.PAD;
            int outer = SideTabs.outerWidth(SideTabLayout.upgradesWidth(room));
            SideTabs.Rect box = SideTabs.flyout(panel, outer, SideTabs.outerHeight(4 * 18), LayoutCheck.MIN_GUI_WIDTH,
                    LayoutCheck.MIN_GUI_HEIGHT);
            assertEquals(panel.right() + SideTabs.GAP + SideTabs.TAB + SideTabs.GAP, box.x(),
                    "a " + width + " wide panel's upgrades open on the right");
        }
    }
}
