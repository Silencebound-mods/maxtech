package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The open per-entry menu: a small box at the mouse with one line per row of {@link EntryMenu}, built once when it
 * opens. Client thread only.
 */
final class EntryMenuPopup {
    static final int ROW = 12;
    private static final int PAD = 4;

    private final EntryMenu.Target target;
    private final List<EntryMenu.Row> rows;
    private final List<Component> labels = new ArrayList<>();
    private final int x;
    private final int y;
    private final int width;

    /**
     * Opens the menu at {@code mouseX}, {@code mouseY}, shifted to stay within the window; null when no row applies.
     */
    static @Nullable EntryMenuPopup open(EntryMenu.Target target, Font font, int mouseX, int mouseY, int screenWidth,
            int screenHeight) {
        List<EntryMenu.Row> rows = EntryMenu.rowsFor(target);
        return rows.isEmpty()
                ? null
                : new EntryMenuPopup(target, rows, font, mouseX, mouseY, screenWidth, screenHeight);
    }

    private EntryMenuPopup(EntryMenu.Target target, List<EntryMenu.Row> rows, Font font, int mouseX, int mouseY,
            int screenWidth, int screenHeight) {
        this.target = target;
        this.rows = rows;
        int widest = 0;
        for (EntryMenu.Row row : rows) {
            Component label = row.label().apply(target);
            labels.add(label);
            widest = Math.max(widest, font.width(label));
        }
        this.width = widest + 2 * PAD + 2;
        int height = rows.size() * ROW + 2 * PAD;
        this.x = Math.max(0, Math.min(mouseX, screenWidth - width));
        this.y = Math.max(0, Math.min(mouseY, screenHeight - height));
    }

    private int height() {
        return rows.size() * ROW + 2 * PAD;
    }

    boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
    }

    /** The row index under the mouse, -1 for none. */
    int rowAt(double mouseX, double mouseY) {
        if (!contains(mouseX, mouseY)) {
            return -1;
        }
        int row = (int) (mouseY - y - PAD) / ROW;
        return mouseY - y - PAD < 0 || row >= rows.size() ? -1 : row;
    }

    /** Runs the row under the mouse; whether there was one. */
    boolean click(double mouseX, double mouseY) {
        int row = rowAt(mouseX, mouseY);
        if (row < 0) {
            return false;
        }
        rows.get(row).action().accept(target);
        return true;
    }

    void render(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        AccentFrame.box(graphics, x, y, width, height());
        int hovered = rowAt(mouseX, mouseY);
        for (int i = 0; i < rows.size(); i++) {
            int top = y + PAD + i * ROW;
            if (i == hovered) {
                graphics.fill(x + 2, top, x + width - 2, top + ROW, AccentFrame.slot());
            }
            graphics.text(font, labels.get(i), x + PAD + 1, top + 2,
                    i == hovered ? AccentFrame.barTop() : AccentFrame.text(), false);
        }
    }
}
