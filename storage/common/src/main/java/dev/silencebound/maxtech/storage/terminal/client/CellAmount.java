package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;

/**
 * Draws the amount of a terminal grid cell in small text at the cell's bottom right, so labels of neighbouring cells
 * never touch. The text ignores the text size option: it has to fit the 16-pixel icon at any setting.
 */
public final class CellAmount {
    /** The usual label size, two thirds of normal text. */
    public static final float SCALE = 2.0F / 3.0F;
    /** The widest a label may be drawn, in pixels: the icon's 16 plus the cell's one-pixel margin. */
    public static final int MAX_WIDTH = 17;

    private CellAmount() {
    }

    /** The scale for a label of {@code width} unscaled pixels: {@link #SCALE}, smaller when it would not fit. */
    public static float scaleFor(int width) {
        return width * SCALE <= MAX_WIDTH ? SCALE : MAX_WIDTH / (float) width;
    }

    /** Draws {@code label} with its bottom-right corner at the bottom right of the icon in the cell at x, y. */
    public static void draw(GuiGraphicsExtractor graphics, Font font, String label, int x, int y, int colour) {
        int width = font.width(label);
        float scale = scaleFor(width);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 17 - width * scale, y + 17 - 8 * scale);
        graphics.pose().scale(scale, scale);
        graphics.text(font, label, 0, 0, colour, true);
        graphics.pose().popMatrix();
    }
}
