package dev.silencebound.maxtech.storage.tool.uplink.client;

import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.tool.universal.UniversalMode;
import dev.silencebound.maxtech.storage.tool.universal.client.UniversalScreens;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkMenu;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkSettings;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;

/**
 * The pocket uplink's GUI in the Accent Frame style: three switches (overflow, magnet, allow or deny list) and the
 * list's slots above the player's inventory. A click on a list slot with an item on the cursor lists that item, an
 * empty-handed click clears the slot. Every click is a menu button the server applies. Client only.
 */
public final class UplinkScreen extends ExtractContainerScreen<UplinkMenu> {
    private static final int SWITCH_WIDTH = 51;
    private static final int SWITCH_GAP = 3;
    private static final int SWITCH_HEIGHT = 14;

    public UplinkScreen(UplinkMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, UplinkMenu.WIDTH, UplinkMenu.HEIGHT);
        this.inventoryLabelY = -100;
        this.titleLabelY = -100;
    }

    @Override
    protected void init() {
        super.init();
        if (menu.universal()) {
            UniversalScreens.addButtons(font, leftPos, topPos, menu.containerId, UniversalMode.UPLINK,
                    this::addRenderableWidget);
        }
    }

    private static int switchX(int index) {
        return UplinkMenu.INVENTORY_X + index * (SWITCH_WIDTH + SWITCH_GAP);
    }

    private static int slotX(int index) {
        return UplinkMenu.LIST_X + index * 18;
    }

    private boolean inSwitch(int index, double mouseX, double mouseY) {
        double x = mouseX - leftPos - switchX(index);
        double y = mouseY - topPos - UplinkMenu.SWITCH_Y;
        return x >= 0 && x < SWITCH_WIDTH && y >= 0 && y < SWITCH_HEIGHT;
    }

    /** The list slot under the mouse, or -1. */
    private int listSlotAt(double mouseX, double mouseY) {
        double y = mouseY - topPos - UplinkMenu.LIST_Y;
        double x = mouseX - leftPos - UplinkMenu.LIST_X;
        if (y < 0 || y >= 16 || x < 0 || x >= UplinkSettings.SLOTS * 18) {
            return -1;
        }
        return x % 18 < 16 ? (int) (x / 18) : -1;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        UplinkSettings settings = menu.settings();
        String[] labels = {settings.active() ? UplinkContent.GUI_OVERFLOW_ON_KEY : UplinkContent.GUI_OVERFLOW_OFF_KEY,
                settings.magnet() ? UplinkContent.GUI_MAGNET_ON_KEY : UplinkContent.GUI_MAGNET_OFF_KEY,
                settings.deny() ? UplinkContent.GUI_DENY_KEY : UplinkContent.GUI_ALLOW_KEY};
        for (int i = 0; i < labels.length; i++) {
            AccentFrame.button(graphics, font, leftPos + switchX(i), topPos + UplinkMenu.SWITCH_Y, SWITCH_WIDTH,
                    SWITCH_HEIGHT, Component.translatable(labels[i]), inSwitch(i, mouseX, mouseY), mouseX, mouseY);
        }
        List<Item> filter = settings.filter();
        for (int i = 0; i < UplinkSettings.SLOTS; i++) {
            int x = leftPos + slotX(i);
            int y = topPos + UplinkMenu.LIST_Y;
            if (i < filter.size()) {
                graphics.fill(x - 2, y - 2, x + 18, y + 18, AccentFrame.accent());
            }
            AccentFrame.slot(graphics, x, y);
            if (i < filter.size()) {
                graphics.item(filter.get(i).getDefaultInstance(), x, y);
            }
        }
        for (var slot : menu.slots) {
            AccentFrame.slot(graphics, leftPos + slot.x, topPos + slot.y);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        UplinkSettings settings = menu.settings();
        AccentFrame.text(graphics, font,
                Component.translatable(
                        settings.deny() ? UplinkContent.GUI_HINT_DENY_KEY : UplinkContent.GUI_HINT_ALLOW_KEY),
                8, 8, imageWidth - 16, AccentFrame.label(), xm, ym);
        AccentFrame.text(graphics, font, Component.translatable(UplinkContent.GUI_HINT_KEY), 8, 63, imageWidth - 16,
                AccentFrame.label(), xm, ym);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (minecraft != null && minecraft.gameMode != null) {
            for (int i = 0; i < 3; i++) {
                if (inSwitch(i, event.x(), event.y())) {
                    int button = i == 0
                            ? UplinkMenu.BUTTON_OVERFLOW
                            : i == 1 ? UplinkMenu.BUTTON_MAGNET : UplinkMenu.BUTTON_MODE;
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
                    return true;
                }
            }
            int slot = listSlotAt(event.x(), event.y());
            if (slot >= 0) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, slot);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
