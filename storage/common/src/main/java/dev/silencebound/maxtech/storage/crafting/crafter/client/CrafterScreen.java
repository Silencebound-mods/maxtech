package dev.silencebound.maxtech.storage.crafting.crafter.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterMenu;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.devicetab.client.DeviceScreen;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The Crafter's screen in the Accent Frame style: its status with the reason when stuck, crafts in flight of how many
 * at once, and the side tabs: upgrades (the speed cards) and label, which sets its group. Client only.
 */
public final class CrafterScreen extends DeviceScreen<CrafterMenu> {
    private static final int ROW = 12;

    public CrafterScreen(CrafterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, CrafterMenu.WIDTH, CrafterMenu.HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelX = CrafterMenu.INVENTORY_X;
        this.inventoryLabelY = CrafterMenu.INVENTORY_Y - 11;
        tabs.upgrades(menu.cardSlots(), menu.cardsShown(),
                () -> Component.translatable(CrafterContent.INFO_AT_ONCE, menu.inFlight(), menu.parallel()),
                () -> Accent.palette().label());
    }

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        for (Slot slot : menu.slots) {
            if (slot.isActive()) {
                AccentFrame.slot(graphics, leftPos + slot.x, topPos + slot.y);
            }
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        int width = imageWidth - 16;
        StuckReason stuck = menu.stuck();
        Component status = stuck != null
                ? Component.translatable(CrafterContent.INFO_STUCK, Component.translatable(stuck.translationKey()))
                : Component.translatable(CrafterContent.statusKey(menu.status()));
        AccentFrame.text(graphics, font, status, 8, 22, width, AccentFrame.text(), xm, ym);
        AccentFrame.text(graphics, font,
                Component.translatable(CrafterContent.INFO_AT_ONCE, menu.inFlight(), menu.parallel()), 8, 22 + ROW,
                width, AccentFrame.label(), xm, ym);
        AccentFrame.text(graphics, font, Component.translatable(CrafterContent.GROUP_HINT), 8, 22 + 2 * ROW, width,
                AccentFrame.label(), xm, ym);
        TextScale.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY + 1, AccentFrame.label(),
                false);
    }
}
