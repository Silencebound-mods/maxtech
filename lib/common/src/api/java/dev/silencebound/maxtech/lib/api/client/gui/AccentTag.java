package dev.silencebound.maxtech.lib.api.client.gui;

import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import org.jetbrains.annotations.ApiStatus;

/**
 * A tag: a small word in a box filled with a state colour and dark or light text, whichever reads ("RUNNING" in green,
 * "SIMULATE" in cyan). It is as wide as its text ({@link #width}) unless the caller gives a width. A tag only shows a
 * state; a word the player switches on and off is an {@link AccentButton} lit while on. Client only for drawing; the
 * size math is plain arithmetic.
 */
@ApiStatus.Experimental
public final class AccentTag {
    /** Room between the edge and the text, left and right. */
    public static final int PAD = 3;
    private static final int DARK_INK = 0xFF0C0E10;
    private static final int LIGHT_INK = 0xFFFFFFFF;

    private AccentTag() {
    }

    /** A tag's height for {@code font}: edge, one pixel above the text, the text. */
    public static int height(Font font) {
        return Accent.textHeight(font) + 3;
    }

    /** The width of a tag for text {@code textWidth} wide. */
    public static int width(int textWidth) {
        return textWidth + 2 * PAD + 2;
    }

    /** Draws a tag as wide as its text and returns its width. */
    public static int draw(GuiGraphicsExtractor graphics, Font font, int x, int y, String text, int colour) {
        int width = width(TextScale.width(font, text));
        draw(graphics, font, x, y, width, text, colour);
        return width;
    }

    /** Draws a tag {@code width} wide, its text centred. */
    public static void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, String text,
            int colour) {
        int height = height(font);
        int ink = ink(colour);
        graphics.fill(x, y, x + width, y + height, ink);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, colour);
        TextScale.text(graphics, font, text, x + (width - TextScale.width(font, text) + 1) / 2, y + 2, ink, false);
    }

    /** The rim and text colour on a tag filled with {@code fill}: near-black on light fills, white on dark ones. */
    public static int ink(int fill) {
        return Palette.contrast(fill, DARK_INK) >= Palette.contrast(fill, LIGHT_INK) ? DARK_INK : LIGHT_INK;
    }
}
