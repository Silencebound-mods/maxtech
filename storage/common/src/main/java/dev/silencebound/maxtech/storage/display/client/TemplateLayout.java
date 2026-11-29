package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.storage.display.DisplayStyles;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.StyleTexts;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.TemplateReader;
import dev.silencebound.maxtech.storage.display.template.TemplateTexts;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * A custom display's template ({@link DisplayTemplate}) laid out in font pixels with the slot values the client has:
 * one row per line, the part after {@code {right}} measured on its own so the painter puts it against the right edge.
 * The world's screens and the editor's preview draw the same layout through {@link ScreenPainter}. Built once per
 * template, value update and language, then only drawn. Client only.
 */
public final class TemplateLayout {
    /** A row's height in font pixels (the font's line plus one pixel). */
    public static final int ROW = 10;
    /** Least room between a row's left and right parts, in font pixels. */
    public static final int GAP = 6;

    /** One row: its left and right parts and their widths in font pixels. */
    public record Row(FormattedCharSequence left, int leftWidth, FormattedCharSequence right, int rightWidth) {
    }

    private final List<Row> rows;
    private final int width;

    private TemplateLayout(List<Row> rows, int width) {
        this.rows = rows;
        this.width = width;
    }

    public List<Row> rows() {
        return rows;
    }

    /** The widest row with its gap, in font pixels. */
    public int width() {
        return width;
    }

    /** The height of all rows in font pixels. */
    public int height() {
        return rows.size() * ROW;
    }

    /** {@code template} laid out with the values of {@code view}. */
    public static TemplateLayout build(DisplayTemplate template, DisplayView view, Font font) {
        List<Row> rows = new ArrayList<>(template.lines().size());
        int width = 1;
        for (DisplayTemplate.Line line : template.lines()) {
            MutableComponent left = runs(line.left(), template, view);
            MutableComponent right = runs(line.right(), template, view);
            int leftWidth = font.width(left);
            int rightWidth = font.width(right);
            rows.add(new Row(left.getVisualOrderText(), leftWidth, right.getVisualOrderText(), rightWidth));
            width = Math.max(width, leftWidth + (rightWidth > 0 ? GAP + rightWidth : 0));
        }
        return new TemplateLayout(List.copyOf(rows), width);
    }

    private static MutableComponent runs(List<DisplayTemplate.Run> runs, DisplayTemplate template, DisplayView view) {
        MutableComponent out = Component.empty();
        for (DisplayTemplate.Run run : runs) {
            String text = run instanceof DisplayTemplate.Text plain
                    ? plain.text()
                    : run instanceof DisplayTemplate.Value value ? value(template, view, value.slot()) : "";
            out.append(Component.literal(text).withStyle(style(run.style())));
        }
        return out;
    }

    /** The vanilla style of a run: its colour from the Accent palette, bold. */
    static Style style(DisplayTemplate.Style style) {
        Style out = Style.EMPTY;
        DisplayTemplate.Colour colour = style.colour();
        if (colour != null) {
            out = out.withColor(rgb(colour));
        }
        return style.bold() ? out.withBold(true) : out;
    }

    /** The RGB of a template colour: Lib's Accent palette. */
    public static int rgb(DisplayTemplate.Colour colour) {
        return 0xFFFFFF & switch (colour) {
            case CYAN -> Accent.BAR_TOP;
            case AMBER -> Accent.AMBER;
            case GREEN -> Accent.GREEN;
            case RED -> Accent.RED;
            case GOLD -> Accent.GOLD;
            case DIM -> Accent.LABEL;
            case BRIGHT -> Accent.BRIGHT;
        };
    }

    /** The text of slot {@code slot}: its value as the screen shows it. */
    static String value(DisplayTemplate template, DisplayView view, int slot) {
        long[] values = view.templateValues();
        if (slot >= values.length || slot >= template.slots().size()) {
            return Component.translatable(TemplateTexts.UNKNOWN_VALUE).getString();
        }
        @Nullable
        Item item = view.templateItems()[slot];
        return format(template.slots().get(slot).kind(), values[slot], item);
    }

    /** {@code value} of a slot of {@code kind} as text; {@code item} is the item it shows, if any. */
    static String format(DisplayTemplate.Kind kind, long value, @Nullable Item item) {
        if (value == DisplayView.NO_TEMPLATE_VALUE) {
            return Component.translatable(TemplateTexts.UNKNOWN_VALUE).getString();
        }
        if (value == TemplateReader.NONE) {
            return Component.translatable(TemplateTexts.NONE).getString();
        }
        return switch (kind) {
            case RATE -> value > 0 ? "+" + AmountFormat.compact(value) : signed(value);
            case POWER_IN, POWER_OUT -> signed(value);
            case TOP -> item == null
                    ? Component.translatable(TemplateTexts.NONE).getString()
                    : Component.translatable(TemplateTexts.TOP, Component.translatable(item.getDescriptionId()),
                            AmountFormat.compact(value)).getString();
            case ETA_FULL, ETA_EMPTY -> {
                int unit = DisplayStyles.unit(value);
                yield Component.translatable(StyleTexts.unit(unit), DisplayStyles.amount(value, unit)).getString();
            }
            default -> AmountFormat.compact(value);
        };
    }

    private static String signed(long value) {
        return value < 0 ? "-" + AmountFormat.compact(-value) : AmountFormat.compact(value);
    }
}
