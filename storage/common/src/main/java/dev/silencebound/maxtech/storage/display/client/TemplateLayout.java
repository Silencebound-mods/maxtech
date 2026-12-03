package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.storage.display.DisplayStyles;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.StyleTexts;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.TemplateReader;
import dev.silencebound.maxtech.storage.display.template.TemplateTexts;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.storage.shim.render.ItemStackRenderState;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A custom display's template ({@link DisplayTemplate}) laid out in font pixels with the slot values the client has:
 * one row per line, the part after {@code {right}} measured on its own so the painter puts it against the right edge.
 * Text and values make text pieces; each widget is a piece of its own, sized in font pixels so it scales with the line.
 * The world's screens and the editor's preview draw the same layout through {@link ScreenPainter}. Built once per
 * template, value update and language, then only drawn. Client only.
 */
public final class TemplateLayout {
    /** A row's height in font pixels (the font's line plus one pixel). */
    public static final int ROW = 10;
    /** Least room between a row's left and right parts, in font pixels. */
    public static final int GAP = 6;
    /** A bar's width, and its top and height below the row's top, in font pixels. */
    public static final int BAR_WIDTH = 40;
    public static final float BAR_TOP = 2;
    public static final float BAR_HEIGHT = 4;
    /** An icon's square, from the row's top, in font pixels. */
    public static final int ICON = 8;
    /** A light's diameter in font pixels; it is centred on the text's middle. */
    public static final int LIGHT = 7;
    /** The middle of the text below the row's top, in font pixels. */
    public static final float MIDDLE = 4;
    /** Room on each side of a widget, in font pixels. */
    public static final int PAD = 1;
    /** A bar's fill when a value is not known. */
    public static final float NO_FILL = -1;

    /**
     * One piece of a row, {@code x} font pixels from its part's left edge: text, or a widget. A bar has its
     * {@code fill} (0 to 1, {@link #NO_FILL} while a value is not known) and {@code colour} (RGB of its tag, -1 for the
     * screen's accent); a light has its tone ({@link ScreenRows#GOOD} to {@link ScreenRows#BAD}, {@link ScreenRows#DIM}
     * while not known) in {@code colour}; an icon has its stack and model, or for a resource of another kind (a
     * chemical) its look's sprite.
     */
    public static final class Piece {
        public final int x;
        public final @Nullable FormattedCharSequence text;
        public final DisplayTemplate.@Nullable Widget widget;
        public final float fill;
        public final int colour;
        public final ItemStack icon;
        /** The icon's model, filled by the renderer each frame; null for other pieces and unknown items. */
        public final @Nullable ItemStackRenderState model;
        /** The icon of a resource of another kind than items; null for other pieces and items. */
        public final @Nullable ResourceSprite sprite;

        Piece(int x, @Nullable FormattedCharSequence text, DisplayTemplate.@Nullable Widget widget, float fill,
                int colour, ItemStack icon) {
            this(x, text, widget, fill, colour, icon, null);
        }

        Piece(int x, @Nullable FormattedCharSequence text, DisplayTemplate.@Nullable Widget widget, float fill,
                int colour, ItemStack icon, @Nullable ResourceSprite sprite) {
            this.x = x;
            this.text = text;
            this.widget = widget;
            this.fill = fill;
            this.colour = colour;
            this.icon = icon;
            this.model = icon.isEmpty() ? null : new ItemStackRenderState();
            this.sprite = sprite;
        }
    }

    /** One row: its left and right pieces and their widths in font pixels. */
    public record Row(List<Piece> left, int leftWidth, List<Piece> right, int rightWidth) {
    }

    /** Measures the text of runs {@code from} to {@code to} (no widgets among them) in font pixels. */
    @FunctionalInterface
    interface TextWidth {
        int width(List<DisplayTemplate.Run> runs, int from, int to);
    }

    /** Runs {@code from} to {@code to} of a part placed at {@code x}, {@code width} font pixels wide. */
    record Segment(int from, int to, int x, int width) {
    }

    /** A part's segments and its whole width in font pixels. */
    record Placed(List<Segment> segments, int width) {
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

    /** A widget's width in font pixels, without its padding. */
    static int width(DisplayTemplate.Widget widget) {
        return switch (widget) {
            case DisplayTemplate.Bar bar -> BAR_WIDTH;
            case DisplayTemplate.Light light -> LIGHT;
            case DisplayTemplate.Icon icon -> ICON;
        };
    }

    /**
     * Places {@code runs} left to right: consecutive text and values make one segment as wide as {@code text} measures
     * it, each widget one segment with {@link #PAD} on both sides. Pure.
     */
    static Placed place(List<DisplayTemplate.Run> runs, TextWidth text) {
        List<Segment> out = new ArrayList<>(runs.size());
        int x = 0;
        int i = 0;
        while (i < runs.size()) {
            if (runs.get(i) instanceof DisplayTemplate.Widget widget) {
                int w = width(widget);
                out.add(new Segment(i, i + 1, x + PAD, w));
                x += w + 2 * PAD;
                i++;
                continue;
            }
            int j = i;
            while (j < runs.size() && !(runs.get(j) instanceof DisplayTemplate.Widget)) {
                j++;
            }
            int w = text.width(runs, i, j);
            out.add(new Segment(i, j, x, w));
            x += w;
            i = j;
        }
        return new Placed(List.copyOf(out), x);
    }

    /** {@code template} laid out with the values of {@code view}. */
    public static TemplateLayout build(DisplayTemplate template, DisplayView view, Font font) {
        List<Row> rows = new ArrayList<>(template.lines().size());
        int width = 1;
        for (DisplayTemplate.Line line : template.lines()) {
            Part left = part(line.left(), template, view, font);
            Part right = part(line.right(), template, view, font);
            rows.add(new Row(left.pieces(), left.width(), right.pieces(), right.width()));
            width = Math.max(width, left.width() + (right.width() > 0 ? GAP + right.width() : 0));
        }
        return new TemplateLayout(List.copyOf(rows), width);
    }

    private record Part(List<Piece> pieces, int width) {
    }

    private static Part part(List<DisplayTemplate.Run> runs, DisplayTemplate template, DisplayView view, Font font) {
        List<FormattedCharSequence> texts = new ArrayList<>(2);
        Placed placed = place(runs, (all, from, to) -> {
            MutableComponent text = Component.empty();
            for (int i = from; i < to; i++) {
                DisplayTemplate.Run run = all.get(i);
                String shown = run instanceof DisplayTemplate.Text plain
                        ? plain.text()
                        : run instanceof DisplayTemplate.Value value ? value(template, view, value.slot()) : "";
                text.append(Component.literal(shown).withStyle(style(run.style())));
            }
            texts.add(text.getVisualOrderText());
            return font.width(text);
        });
        List<Piece> pieces = new ArrayList<>(placed.segments().size());
        int text = 0;
        long[] values = view.templateValues();
        for (Segment segment : placed.segments()) {
            if (!(runs.get(segment.from()) instanceof DisplayTemplate.Widget widget)) {
                pieces.add(new Piece(segment.x(), texts.get(text++), null, 0, 0, ItemStack.EMPTY));
                continue;
            }
            pieces.add(switch (widget) {
                case DisplayTemplate.Bar bar -> {
                    long value = operand(bar.value(), values);
                    long max = operand(bar.max(), values);
                    float fill = known(value) && known(max) ? DisplayTemplate.fill(value, max) : NO_FILL;
                    DisplayTemplate.Colour colour = bar.style().colour();
                    yield new Piece(segment.x(), null, bar, fill, colour == null ? -1 : rgb(colour), ItemStack.EMPTY);
                }
                case DisplayTemplate.Light light -> {
                    long value = operand(light.value(), values);
                    long warn = operand(light.warn(), values);
                    long bad = operand(light.bad(), values);
                    int tone = known(value) && known(warn) && known(bad)
                            ? DisplayTemplate.tone(value, warn, bad)
                            : ScreenRows.DIM;
                    yield new Piece(segment.x(), null, light, 0, tone, ItemStack.EMPTY);
                }
                case DisplayTemplate.Icon icon -> {
                    @Nullable
                    Item item = Templates.item(icon.item());
                    yield new Piece(segment.x(), null, icon, 0, 0, item == null ? ItemStack.EMPTY : new ItemStack(item),
                            item == null ? sprite(icon.item()) : null);
                }
            });
        }
        return new Part(List.copyOf(pieces), placed.width());
    }

    /**
     * The icon of the resource of another kind with id {@code id} (a chemical), or null when nothing but an item has
     * the id or its kind has no look. Made when the layout is, never per frame.
     */
    static @Nullable ResourceSprite sprite(String id) {
        StoredKey<?> key = Templates.key(id);
        if (key == null || key.type() == ResourceTypes.ITEM) {
            return null;
        }
        ResourceSprite sprite = new ResourceSprite();
        return sprite.set(key) ? sprite : null;
    }

    /** A widget's number: its constant, or its slot's value ({@link DisplayView#NO_TEMPLATE_VALUE} before one). */
    static long operand(DisplayTemplate.Operand operand, long[] values) {
        if (operand.constant()) {
            return operand.number();
        }
        return operand.slot() >= 0 && operand.slot() < values.length
                ? values[operand.slot()]
                : DisplayView.NO_TEMPLATE_VALUE;
    }

    /** Whether {@code value} is a number to draw, not "not sent yet" or "nothing to show". */
    static boolean known(long value) {
        return value != DisplayView.NO_TEMPLATE_VALUE && value != TemplateReader.NONE;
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
            case CYAN -> Accent.theme().barTop();
            case AMBER -> Accent.palette().amber();
            case GREEN -> Accent.palette().green();
            case RED -> Accent.palette().red();
            case GOLD -> Accent.palette().gold();
            case DIM -> Accent.palette().label();
            case BRIGHT -> Accent.palette().bright();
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
