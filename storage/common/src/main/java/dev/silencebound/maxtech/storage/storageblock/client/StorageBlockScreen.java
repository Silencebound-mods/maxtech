package dev.silencebound.maxtech.storage.storageblock.client;

import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.cell.CellContents;
import dev.silencebound.maxtech.storage.devicetab.client.DeviceScreen;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.storageblock.StorageBlockMenu;
import dev.silencebound.maxtech.storage.storageblock.StorageBlockTexts;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import dev.silencebound.maxtech.storage.terminal.client.ResourceIcons;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The storage block's screen in the Accent Frame style: a fill bar with its percent, the bytes used of the capacity,
 * the kinds held, the biggest kinds as icons with their amounts (as of opening the screen), and the device side tabs
 * (priority, label). The rest comes from the menu. Client only.
 */
public final class StorageBlockScreen extends DeviceScreen<StorageBlockMenu> {
    private static final int ROW_BAR = 18;
    private static final int BAR_HEIGHT = 6;
    private static final int ROW_BYTES = 30;
    private static final int ROW_KINDS = 44;
    private static final int ROW_TOP = 58;
    private static final int TOP_COLUMN = 32;
    /** The room the bar leaves right of it for the percent. */
    private static final int PERCENT_ROOM = 30;
    private long shownUsed = -1;
    private long shownTotal = -1;
    private Component percent = Component.empty();
    private final Component[] amounts = new Component[StorageBlockMenu.SHOWN];

    public StorageBlockScreen(StorageBlockMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, StorageBlockMenu.WIDTH, StorageBlockMenu.HEIGHT);
        tabs.priority(menu, () -> true);
        this.titleLabelY = -100;
        this.inventoryLabelY = -100;
        List<CellContents.Entry> top = menu.top().top();
        for (int i = 0; i < amounts.length; i++) {
            amounts[i] = Component.literal(i < top.size() ? AmountFormat.compact(top.get(i).amount()) : "");
        }
    }

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        long total = menu.totalBytes();
        float fraction = total <= 0 ? 0 : (float) Math.min(1.0, (double) menu.usedBytes() / total);
        AccentFrame.horizontalBar(graphics, leftPos + 8, topPos + ROW_BAR, imageWidth - 16 - PERCENT_ROOM, BAR_HEIGHT,
                fraction);
        List<CellContents.Entry> top = menu.top().top();
        for (int i = 0; i < top.size() && i < StorageBlockMenu.SHOWN; i++) {
            CellContents.Entry entry = top.get(i);
            int x = leftPos + 8 + i * TOP_COLUMN;
            if (entry.key().key() instanceof ItemKey item) {
                graphics.item(item.toStack(1), x, topPos + ROW_TOP);
            } else {
                ResourceIcons.draw(graphics, entry.key(), x, topPos + ROW_TOP);
            }
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        long used = menu.usedBytes();
        long total = menu.totalBytes();
        if (used != shownUsed || total != shownTotal) {
            shownUsed = used;
            shownTotal = total;
            percent = Component.translatable(StorageBlockTexts.PERCENT, InfoFormat.percent(used, total));
        }
        AccentFrame.text(graphics, font, percent, imageWidth - 8 - PERCENT_ROOM + 4, ROW_BAR - 1, PERCENT_ROOM - 4,
                AccentFrame.text(), xm, ym);
        AccentFrame.text(graphics, font, StorageBlockTexts.bytes(used, total), 8, ROW_BYTES, imageWidth - 16,
                AccentFrame.text(), xm, ym);
        AccentFrame.text(graphics, font, StorageBlockTexts.kinds(menu.kinds()), 8, ROW_KINDS, imageWidth - 16,
                AccentFrame.label(), xm, ym);
        int count = Math.min(menu.top().top().size(), StorageBlockMenu.SHOWN);
        for (int i = 0; i < count; i++) {
            AccentFrame.text(graphics, font, amounts[i], 8 + i * TOP_COLUMN, ROW_TOP + 18, TOP_COLUMN - 4,
                    AccentFrame.label(), xm, ym);
        }
    }

    /** Over an icon, the kind's name and its exact amount. */
    @Override
    protected void renderTooltip(GuiGraphics portGraphics, int mouseX, int mouseY) {
        super.renderTooltip(portGraphics, mouseX, mouseY);
        List<CellContents.Entry> top = menu.top().top();
        for (int i = 0; i < top.size() && i < StorageBlockMenu.SHOWN; i++) {
            if (ScreenComponents.isHovering(leftPos + 8 + i * TOP_COLUMN, topPos + ROW_TOP, 16, 16, mouseX, mouseY)) {
                CellContents.Entry entry = top.get(i);
                ScreenComponents
                        .tooltip(GuiGraphicsExtractor.of(portGraphics), font,
                                List.of(Component.translatable(StorageBlockTexts.TOP_ENTRY,
                                        ResourceIcons.name(entry.key()), InfoFormat.number(entry.amount()))),
                                mouseX, mouseY);
                return;
            }
        }
    }
}
