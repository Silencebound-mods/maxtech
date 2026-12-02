package dev.silencebound.maxtech.storage.crafting.crafter.client;

import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterMenu;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.label.client.LabelTab;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The Crafter's screen in the Accent Frame style: its status with the reason when stuck, crafts in flight of how many
 * at once, and the label tab that sets its group. Client only.
 */
public final class CrafterScreen extends ExtractContainerScreen<CrafterMenu> {
    private static final int ROW = 12;

    public CrafterScreen(CrafterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, CrafterMenu.WIDTH, CrafterMenu.HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelY = -100;
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(LabelTab.of(this, menu, leftPos, topPos, imageWidth, imageHeight));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        int width = imageWidth - 16;
        StuckReason stuck = menu.stuck();
        Component status = stuck != null
                ? Component.translatable(CrafterContent.INFO_STUCK, Component.translatable(stuck.translationKey()))
                : Component.translatable(CrafterContent.statusKey(menu.status()));
        AccentFrame.text(graphics, font, status, 8, 22, width, AccentFrame.TEXT, xm, ym);
        AccentFrame.text(graphics, font,
                Component.translatable(CrafterContent.INFO_AT_ONCE, menu.inFlight(), menu.parallel()), 8, 22 + ROW,
                width, AccentFrame.LABEL, xm, ym);
        AccentFrame.text(graphics, font, Component.translatable(CrafterContent.GROUP_HINT), 8, 22 + 2 * ROW, width,
                AccentFrame.LABEL, xm, ym);
    }
}
