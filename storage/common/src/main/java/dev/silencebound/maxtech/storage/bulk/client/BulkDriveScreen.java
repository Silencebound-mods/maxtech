package dev.silencebound.maxtech.storage.bulk.client;

import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.bulk.BulkContents;
import dev.silencebound.maxtech.storage.bulk.BulkDriveMenu;
import dev.silencebound.maxtech.storage.bulk.BulkTexts;
import dev.silencebound.maxtech.storage.devicetab.client.DeviceScreen;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The bulk drive's screen in the Accent Frame style: the held kind's icon with the count, how full the drive is of its
 * limit (a bar and "n of max", or "no limit"), and the priority tab; the line on taking items out is the title tab's
 * tooltip. Everything comes from the menu. Client only.
 */
public final class BulkDriveScreen extends DeviceScreen<BulkDriveMenu> {
    private static final int ROW_CONTENTS = 18;
    private static final int ROW_BAR = 40;
    private static final int BAR_HEIGHT = 6;
    private static final int ROW_COUNT = 50;
    private long shownCount = -1;
    private long shownMax = -1;
    private Component count = Component.empty();

    public BulkDriveScreen(BulkDriveMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, BulkDriveMenu.WIDTH, BulkDriveMenu.HEIGHT);
        tabs.priority(menu, () -> true);
        this.titleLabelY = -100;
        this.inventoryLabelY = -100;
    }

    private boolean limited() {
        return menu.max() < Long.MAX_VALUE;
    }

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        AccentFrame.slot(graphics, leftPos + 8, topPos + ROW_CONTENTS);
        BulkContents contents = menu.contents();
        if (contents != null) {
            graphics.item(contents.key().toStack(1), leftPos + 8, topPos + ROW_CONTENTS);
        }
        if (limited()) {
            AccentFrame.horizontalBar(graphics, leftPos + 8, topPos + ROW_BAR, imageWidth - 16, BAR_HEIGHT,
                    (float) Math.min(1.0, (double) menu.count() / menu.max()));
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        AccentFrame.text(graphics, font, BulkTexts.contents(menu.contents()), 30, ROW_CONTENTS + 4, imageWidth - 38,
                AccentFrame.text(), xm, ym);
        long held = menu.count();
        long max = menu.max();
        if (held != shownCount || max != shownMax) {
            shownCount = held;
            shownMax = max;
            count = limited()
                    ? Component.translatable(BulkTexts.OF_MAX, InfoFormat.number(held), InfoFormat.number(max),
                            InfoFormat.percent(held, max))
                    : Component.translatable(BulkTexts.NO_LIMIT, InfoFormat.number(held));
        }
        AccentFrame.text(graphics, font, count, 8, limited() ? ROW_COUNT : ROW_BAR, imageWidth - 16,
                AccentFrame.label(), xm, ym);
    }

    /** Over the title tab, how to take a stack out by hand. */
    @Override
    protected void renderTooltip(GuiGraphics portGraphics, int mouseX, int mouseY) {
        super.renderTooltip(portGraphics, mouseX, mouseY);
        if (ScreenComponents.isHovering(leftPos + 6, topPos - AccentFrame.TAB_HEIGHT + 1, font.width(title) + 12,
                AccentFrame.TAB_HEIGHT, mouseX, mouseY)) {
            ScreenComponents.tooltip(GuiGraphicsExtractor.of(portGraphics), font,
                    List.of(Component.translatable(BulkTexts.HELP)), mouseX, mouseY);
        }
    }
}
