package dev.silencebound.maxtech.storage.devicetab.client;

import dev.silencebound.maxtech.lib.api.client.gui.tab.TabbedScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * A device screen with Storage's side tabs (B09 item 21b): Lib's {@link TabbedScreen} with a {@link DeviceTabs} column.
 * The subclass declares its tabs on {@link #tabs} in its constructor and draws its panel in {@code extractPanel}.
 * Client only.
 */
public abstract class DeviceScreen<M extends AbstractContainerMenu> extends TabbedScreen<M> {
    protected final DeviceTabs tabs;

    protected DeviceScreen(M menu, Inventory inventory, Component title, int width, int height) {
        super(menu, inventory, title, width, height, new DeviceTabs(menu));
        this.tabs = (DeviceTabs) tabs();
    }
}
