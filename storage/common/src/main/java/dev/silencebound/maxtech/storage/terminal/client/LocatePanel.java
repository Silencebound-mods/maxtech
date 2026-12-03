package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.terminal.ItemLocator;
import dev.silencebound.maxtech.storage.terminal.LocatePayloads;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * The locate's result panel over the terminal's grid: the title with the total, one row per place with its amount, a
 * line for the places left out and a hint. A click on a row outlines only that block, a click on the title all of them
 * again. Client thread.
 */
final class LocatePanel {
    static final int ROW = 12;
    private static final int PAD = 4;

    private final LocatePayloads.Result result;
    private final int x;
    private final int y;
    private final int width;

    LocatePanel(LocatePayloads.Result result, int x, int y, int width) {
        this.result = result;
        this.x = x;
        this.y = y;
        this.width = width;
    }

    /** Title, the rows, the "more" line when places are left out, and the hint. */
    private int lines() {
        return 1 + result.rows().size() + (result.places() > result.rows().size() ? 1 : 0) + 1;
    }

    private int height() {
        return lines() * ROW + 2 * PAD;
    }

    boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
    }

    /** The line under the mouse: 0 for the title, 1 and up for the rows, -1 for none. */
    private int lineAt(double mouseY) {
        double inside = mouseY - y - PAD;
        return inside < 0 ? -1 : (int) inside / ROW;
    }

    /** Acts on a click inside the panel: a row outlines its block, the title all of them. */
    void click(double mouseX, double mouseY) {
        int line = lineAt(mouseY);
        if (line == 0) {
            LocateHighlights.show(result.outlines());
        } else if (line >= 1 && line <= result.rows().size()) {
            LocateHighlights.show(List.<BlockPos>of(result.rows().get(line - 1).pos()));
        }
    }

    void render(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        AccentFrame.box(graphics, x, y, width, height());
        int hovered = contains(mouseX, mouseY) ? lineAt(mouseY) : -1;
        int rows = result.rows().size();
        for (int line = 0; line < lines(); line++) {
            int top = y + PAD + line * ROW;
            boolean clickable = line <= rows && !(line == 0 && result.places() == 0);
            if (clickable && line == hovered) {
                graphics.fill(x + 2, top, x + width - 2, top + ROW, AccentFrame.slot());
            }
            Component text;
            int colour = AccentFrame.text();
            if (line == 0) {
                text = ItemLocator.title(result);
                colour = AccentFrame.barTop();
            } else if (line <= rows) {
                text = ItemLocator.line(result.rows().get(line - 1));
                colour = line == hovered ? AccentFrame.barTop() : AccentFrame.text();
            } else if (line == lines() - 1) {
                text = Component.translatable(ItemLocator.HINT_KEY);
                colour = AccentFrame.label();
            } else {
                text = Component.translatable(ItemLocator.MORE_KEY, result.places() - rows);
                colour = AccentFrame.label();
            }
            graphics.text(font, TextFit.fit(text.getString(), width - 2 * PAD - 2, font::width), x + PAD + 1, top + 2,
                    colour, false);
        }
    }
}
