package dev.silencebound.maxtech.lib.api.client.gui.tab;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A side tab's flyout made of rows of settings and text. Rows, top to bottom in the order added:
 * <ul>
 * <li>{@link #setting}: a caption over a full-width {@link AccentButton} (Storage's device tabs).</li>
 * <li>{@link #row}: a label on the left and a compact button on the right, one line high (the machine settings layout);
 * a disabled row's label is dimmed.</li>
 * <li>{@link #header}: a section title in the accent colour.</li>
 * <li>{@link #line}: a line of text.</li>
 * </ul>
 * A button steps its setting: a left click runs {@code forward}, a right click {@code back}; both usually send a menu
 * button or payload, and {@code value} reads the synced value back, so the button shows what the server holds. Rows can
 * hide themselves; the flyout's height follows the rows shown when it opens, and {@link #signature()} tells the
 * {@link TabColumn} when that set changed so it lays the flyout out again. A flyout with no row shown has no tab
 * ({@link #hasContent}). Built on the client thread in a screen's constructor; suppliers are read on the client thread
 * every frame, so they should be cheap.
 */
public final class SettingsFlyout implements SideTabs.Flyout {
    /** The default content width: captioned buttons span it. */
    public static final int WIDTH = 100;
    /** The content width that fits a label and a {@link #ROW_BUTTON} wide button side by side. */
    public static final int ROW_WIDTH = 120;
    /** The width of a {@link #row}'s button, at the content's right edge. */
    public static final int ROW_BUTTON = 60;
    private static final int GAP = 4;
    private static final int ROW_GAP = 1;
    private static final int CAPTION_GAP = 1;

    private enum Kind {
        SETTING, ROW, HEADER, LINE
    }

    private record Row(Kind kind, @Nullable Component caption, @Nullable Supplier<Component> value,
            @Nullable Runnable forward, @Nullable Runnable back, BooleanSupplier enabled,
            @Nullable IntSupplier tooltipKey, @Nullable IntFunction<Component> tooltip,
            @Nullable Supplier<@Nullable Component> line, @Nullable IntSupplier colour, BooleanSupplier shown) {
    }

    private final int width;
    private final List<Row> rows = new ArrayList<>();

    /** An empty flyout {@link #WIDTH} wide. */
    public SettingsFlyout() {
        this(WIDTH);
    }

    /** An empty flyout whose content is {@code width} wide ({@link #ROW_WIDTH} for {@link #row}s). */
    public SettingsFlyout(int width) {
        this.width = width;
    }

    /**
     * Adds a setting: {@code caption} over a button showing {@code value}; a left click runs {@code forward}, a right
     * click {@code back} (null: right clicks do nothing). The tooltip is {@code tooltip} of {@code tooltipKey}, built
     * again only when the key changes.
     */
    public SettingsFlyout setting(Component caption, Supplier<Component> value, Runnable forward,
            @Nullable Runnable back, IntSupplier tooltipKey, IntFunction<Component> tooltip) {
        return setting(caption, value, forward, back, tooltipKey, tooltip, () -> true, () -> true);
    }

    /** {@link #setting} that greys out while {@code enabled} is false and hides while {@code shown} is false. */
    public SettingsFlyout setting(Component caption, Supplier<Component> value, Runnable forward,
            @Nullable Runnable back, IntSupplier tooltipKey, IntFunction<Component> tooltip, BooleanSupplier enabled,
            BooleanSupplier shown) {
        rows.add(new Row(Kind.SETTING, caption, value, forward, back, enabled, tooltipKey, tooltip, null, null, shown));
        return this;
    }

    /**
     * Adds a one-line row: {@code label} on the left, a compact {@link #ROW_BUTTON} wide button showing {@code value}
     * on the right; clicks and tooltip as in {@link #setting}.
     */
    public SettingsFlyout row(Component label, Supplier<Component> value, Runnable forward, @Nullable Runnable back,
            IntSupplier tooltipKey, IntFunction<Component> tooltip) {
        return row(label, value, forward, back, tooltipKey, tooltip, () -> true, () -> true);
    }

    /**
     * {@link #row} that greys out (button and label) while {@code enabled} is false and hides while {@code shown} is
     * false.
     */
    public SettingsFlyout row(Component label, Supplier<Component> value, Runnable forward, @Nullable Runnable back,
            IntSupplier tooltipKey, IntFunction<Component> tooltip, BooleanSupplier enabled, BooleanSupplier shown) {
        rows.add(new Row(Kind.ROW, label, value, forward, back, enabled, tooltipKey, tooltip, null, null, shown));
        return this;
    }

    /** Adds a section title in the accent colour. */
    public SettingsFlyout header(Component title) {
        return header(title, () -> true);
    }

    /** {@link #header} that hides while {@code shown} is false. */
    public SettingsFlyout header(Component title, BooleanSupplier shown) {
        rows.add(new Row(Kind.HEADER, title, null, null, null, () -> true, null, null, null, null, shown));
        return this;
    }

    /** Adds a line of text in {@code colour}; hidden while {@code line} gives null or {@code shown} is false. */
    public SettingsFlyout line(Supplier<@Nullable Component> line, IntSupplier colour, BooleanSupplier shown) {
        rows.add(new Row(Kind.LINE, null, null, null, null, () -> true, null, null, line, colour, shown));
        return this;
    }

    /** Whether any row shows now; a flyout without rows has no tab. */
    public boolean anyShown() {
        return signature() != 0;
    }

    @Override
    public boolean hasContent() {
        return anyShown();
    }

    /** One bit per row that shows now (rows past the 31st share the last bit). */
    @Override
    public int signature() {
        int signature = 0;
        for (int i = 0; i < rows.size(); i++) {
            if (shows(rows.get(i))) {
                signature |= 1 << Math.min(i, 30);
            }
        }
        return signature;
    }

    private static boolean shows(Row row) {
        if (!row.shown.getAsBoolean()) {
            return false;
        }
        Supplier<@Nullable Component> line = row.line;
        return line == null || line.get() != null;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        Font font = Minecraft.getInstance().font;
        int height = 0;
        int lastGap = 0;
        for (Row row : rows) {
            if (shows(row)) {
                lastGap = gapAfter(row);
                height += rowHeight(font, row) + lastGap;
            }
        }
        return Math.max(0, height - lastGap);
    }

    private static int rowHeight(Font font, Row row) {
        int line = TextScale.lineHeight(font);
        return switch (row.kind) {
            case SETTING -> line + CAPTION_GAP + AccentButton.HEIGHT;
            case ROW -> Math.max(line, AccentButton.COMPACT_HEIGHT);
            case HEADER, LINE -> line;
        };
    }

    private static int gapAfter(Row row) {
        return row.kind == Kind.ROW || row.kind == Kind.HEADER ? ROW_GAP : GAP;
    }

    @Override
    public void init(SideTabs.Rect content, Consumer<AbstractWidget> add) {
        Font font = Minecraft.getInstance().font;
        int y = content.y();
        for (Row row : rows) {
            if (!shows(row)) {
                continue;
            }
            Supplier<Component> value = row.value;
            Runnable forward = row.forward;
            if (value != null && forward != null) {
                AccentButton button;
                if (row.kind == Kind.SETTING) {
                    int buttonY = y + TextScale.lineHeight(font) + CAPTION_GAP;
                    button = new AccentButton(content.x(), buttonY, content.width(), AccentButton.HEIGHT, value.get(),
                            row.enabled, forward);
                } else {
                    button = new AccentButton(content.right() - ROW_BUTTON, y, ROW_BUTTON, AccentButton.COMPACT_HEIGHT,
                            value.get(), row.enabled, forward);
                }
                button.label(value);
                Runnable back = row.back;
                if (back != null) {
                    button.onRightClick(back);
                }
                IntSupplier key = row.tooltipKey;
                IntFunction<Component> tooltip = row.tooltip;
                if (key != null && tooltip != null) {
                    button.tooltip(key, tooltip);
                }
                add.accept(button);
            }
            y += rowHeight(font, row) + gapAfter(row);
        }
    }

    @Override
    public void extract(GuiGraphicsExtractor graphics, Font font, SideTabs.Rect content, int mouseX, int mouseY) {
        int y = content.y();
        for (Row row : rows) {
            if (!shows(row)) {
                continue;
            }
            Component caption = row.caption;
            switch (row.kind) {
                case SETTING -> {
                    if (caption != null) {
                        Accent.text(graphics, font, caption, content.x(), y, content.width(), Accent.palette().label(),
                                mouseX, mouseY);
                    }
                }
                case ROW -> {
                    if (caption != null) {
                        int textY = y + (AccentButton.COMPACT_HEIGHT - TextScale.lineHeight(font) + 1) / 2;
                        int colour = row.enabled.getAsBoolean() ? Accent.palette().label() : Accent.palette().dim();
                        Accent.text(graphics, font, caption, content.x(), textY, content.width() - ROW_BUTTON - 2,
                                colour, mouseX, mouseY);
                    }
                }
                case HEADER -> {
                    if (caption != null) {
                        Accent.text(graphics, font, caption, content.x(), y, content.width(), Accent.theme().accent(),
                                mouseX, mouseY);
                    }
                }
                case LINE -> {
                    Supplier<@Nullable Component> line = row.line;
                    Component text = line == null ? null : line.get();
                    IntSupplier colour = row.colour;
                    if (text != null) {
                        Accent.text(graphics, font, text, content.x(), y, content.width(),
                                colour == null ? Accent.theme().text() : colour.getAsInt(), mouseX, mouseY);
                    }
                }
            }
            y += rowHeight(font, row) + gapAfter(row);
        }
    }
}
