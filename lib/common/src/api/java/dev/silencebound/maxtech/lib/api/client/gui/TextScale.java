package dev.silencebound.maxtech.lib.api.client.gui;

import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix3x2f;

/**
 * The client's text size option for MaxTech screens, independent of the GUI scale. Screens draw text through
 * {@link #text} and size layouts with {@link #width} and {@link #lineHeight}, so the option changes both what is drawn
 * and the room it takes. Text is scaled around its top-left corner. Client thread only.
 */
@ApiStatus.Experimental
public final class TextScale {
    /** Config value for the unscaled size. */
    public static final String NORMAL = "normal";
    /** Config value for 1.25 times. */
    public static final String LARGE = "large";
    /** Config value for 1.5 times. */
    public static final String LARGER = "larger";

    private static volatile Supplier<String> option = () -> NORMAL;

    private TextScale() {
    }

    /**
     * Sets where the option is read from; Lib calls it once at client init with its client config. Until then the size
     * is {@link #NORMAL}.
     *
     * @param source
     *            read on every draw on the client thread; must not throw
     */
    @ApiStatus.Internal
    public static void setOptionSource(Supplier<String> source) {
        option = source;
    }

    /** The factor for a config value; anything unknown is 1. */
    public static float factorFor(String option) {
        return switch (option) {
            case LARGE -> 1.25F;
            case LARGER -> 1.5F;
            default -> 1.0F;
        };
    }

    /** The current factor: 1, 1.25 or 1.5. */
    public static float factor() {
        return factorFor(option.get());
    }

    /** {@code width} (an unscaled text width) as drawn, rounded up. */
    public static int scaled(int width) {
        return scaled(width, factor());
    }

    /** {@code width} times {@code factor}, rounded up. */
    public static int scaled(int width, float factor) {
        return (int) Math.ceil(width * factor);
    }

    /** The unscaled width that still fits into {@code pixels} once drawn at {@code factor}, for trimming. */
    public static int unscaledFit(int pixels, float factor) {
        return (int) Math.floor(pixels / factor);
    }

    /** Width of {@code text} as drawn at the current size. */
    public static int width(Font font, String text) {
        return scaled(font.width(text));
    }

    /** Width of {@code text} as drawn at the current size. */
    public static int width(Font font, Component text) {
        return scaled(font.width(text));
    }

    /** Width of {@code text} as drawn at the current size. */
    public static int width(Font font, FormattedCharSequence text) {
        return scaled(font.width(text));
    }

    /** Line height at the current size, for row heights and line steps. */
    public static int lineHeight(Font font) {
        return scaled(font.lineHeight);
    }

    /** Draws {@code text} like {@code graphics.text}, at the current size. */
    public static void text(GuiGraphicsExtractor graphics, Font font, String text, int x, int y, int colour,
            boolean shadow) {
        float f = factor();
        if (LayoutCheck.recording()) {
            record(graphics, font, text, x, y, f);
        }
        if (f == 1.0F) {
            graphics.text(font, text, x, y, colour, shadow);
            return;
        }
        begin(graphics, x, y, f);
        graphics.text(font, text, 0, 0, colour, shadow);
        graphics.pose().popMatrix();
    }

    /** See {@link #text(GuiGraphicsExtractor, Font, String, int, int, int, boolean)}. */
    public static void text(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int colour,
            boolean shadow) {
        float f = factor();
        if (LayoutCheck.recording()) {
            record(graphics, font, text, x, y, f);
        }
        if (f == 1.0F) {
            graphics.text(font, text, x, y, colour, shadow);
            return;
        }
        begin(graphics, x, y, f);
        graphics.text(font, text, 0, 0, colour, shadow);
        graphics.pose().popMatrix();
    }

    /** See {@link #text(GuiGraphicsExtractor, Font, String, int, int, int, boolean)}. */
    public static void text(GuiGraphicsExtractor graphics, Font font, FormattedCharSequence text, int x, int y,
            int colour, boolean shadow) {
        float f = factor();
        if (LayoutCheck.recording()) {
            record(graphics, font, text, x, y, f);
        }
        if (f == 1.0F) {
            graphics.text(font, text, x, y, colour, shadow);
            return;
        }
        begin(graphics, x, y, f);
        graphics.text(font, text, 0, 0, colour, shadow);
        graphics.pose().popMatrix();
    }

    /**
     * Records the run for {@link LayoutCheck}, in screen coordinates through the current pose and inside the scissor.
     */
    private static void record(GuiGraphicsExtractor graphics, Font font, Object text, int x, int y, float factor) {
        String plain;
        int width;
        if (text instanceof String string) {
            plain = string;
            width = font.width(string);
        } else if (text instanceof Component component) {
            plain = component.getString();
            width = font.width(component);
        } else {
            FormattedCharSequence sequence = (FormattedCharSequence) text;
            StringBuilder out = new StringBuilder();
            sequence.accept((index, style, codePoint) -> {
                out.appendCodePoint(codePoint);
                return true;
            });
            plain = out.toString();
            width = font.width(sequence);
        }
        Matrix3x2f pose = graphics.pose();
        int left = Math.round(pose.m00() * x + pose.m20());
        int top = Math.round(pose.m11() * y + pose.m21());
        int w = Math.round(pose.m00() * width * factor);
        int h = Math.round(pose.m11() * (font.lineHeight - 1) * factor);
        ScreenRectangle clip = graphics.peekScissorStack();
        if (clip == null) {
            LayoutCheck.text(plain, left, top, w, h);
        } else {
            LayoutCheck.text(plain, left, top, w, h, clip.left(), clip.top(), clip.right(), clip.bottom());
        }
    }

    private static void begin(GuiGraphicsExtractor graphics, int x, int y, float factor) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(factor, factor);
    }
}
