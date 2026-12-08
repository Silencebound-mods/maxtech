/**
 * Side tabs for MaxTech screens, client side only (owner decisions 2026-10-18 and 2026-12-08): one column of icon tabs
 * on the panel's right edge, in a fixed order, showing only the tabs present with no gaps, each opening a flyout beside
 * the panel. A screen extends {@link dev.silencebound.maxtech.lib.api.client.gui.tab.TabbedScreen} and declares its
 * tabs on its {@link dev.silencebound.maxtech.lib.api.client.gui.tab.TabColumn} in its constructor: any
 * {@link dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs.Flyout}, rows of buttons in a
 * {@link dev.silencebound.maxtech.lib.api.client.gui.tab.SettingsFlyout}, a
 * {@link dev.silencebound.maxtech.lib.api.client.gui.tab.LabelFlyout} or the menu's upgrade slots
 * ({@link dev.silencebound.maxtech.lib.api.client.gui.tab.UpgradesFlyout}). The menu side's pieces (slot places and
 * {@link dev.silencebound.maxtech.lib.api.menu.UpgradeSlot}) are in {@code lib.api.menu}. Never load these classes on a
 * dedicated server; call from the client thread.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.client.gui.tab;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
