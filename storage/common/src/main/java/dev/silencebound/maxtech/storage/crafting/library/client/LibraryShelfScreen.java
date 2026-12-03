package dev.silencebound.maxtech.storage.crafting.library.client;

import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfMenu;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * A library shelf's slots in the Accent Frame style: the four memory slots, a line on how memory adds recipes, and the
 * inventory. Client only.
 */
public final class LibraryShelfScreen extends ExtractContainerScreen<LibraryShelfMenu> {
    public LibraryShelfScreen(LibraryShelfMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, LibraryShelfMenu.WIDTH, LibraryShelfMenu.HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelX = LibraryShelfMenu.INVENTORY_X;
        this.inventoryLabelY = LibraryShelfMenu.INVENTORY_Y - 11;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        for (Slot slot : menu.slots) {
            AccentFrame.slot(graphics, leftPos + slot.x, topPos + slot.y);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        AccentFrame.text(graphics, font, Component.translatable(LibraryContent.SHELF_HELP), 8,
                LibraryShelfMenu.SLOTS_Y + 21, imageWidth - 16, AccentFrame.label(), xm, ym);
        TextScale.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY + 1, AccentFrame.label(),
                false);
    }
}
