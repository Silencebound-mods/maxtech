package dev.silencebound.maxtech.lib.client.tooltip;

import dev.silencebound.maxtech.lib.api.client.gui.FluidLook;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipBar;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * Draws one {@link RichTooltips.RowTooltip} row: icon lines, label and value pairs with the value on the right edge,
 * bars under a line, tier pips, group headers with a hairline and the key hint. Everything is drawn in
 * {@link #extractImage}, which gets the tooltip's full width, so values and bars reach the right edge. Vanilla builds
 * these every frame a tooltip shows; drawing allocates nothing but the key hint's split text, which is cached.
 */
public final class ClientRowTooltip implements ClientTooltipComponent {
    /** A text row's height, as vanilla's text lines. */
    static final int LINE = 10;
    /** The bar's height under its line, outline included. */
    static final int BAR = 6;
    /** The space between an icon and its text. */
    static final int ICON_GAP = 3;
    /** The least space between a label and its right-aligned value. */
    static final int VALUE_GAP = 12;
    /** The narrowest a bar is. */
    static final int MIN_BAR = 80;
    /** Headers and the hint line: dim grey. */
    static final int HEADER_TEXT = 0xFF7F8790;
    static final int HAIRLINE = 0xFF3A4048;
    static final int HINT_TEXT = 0xFF666666;
    static final int KEY_FILL = 0xFF2D343B;
    static final int KEY_EDGE = 0xFF4A525A;
    static final int BAR_OUTLINE = 0xFF0C0E10;
    static final int BAR_TRACK = 0xFF2A2F35;
    static final int SEGMENT_GAP = 0xFF14181C;
    static final int PIP_OFF = 0xFF4A5257;
    static final int PIP = 5;

    private final TooltipLayout.Row row;
    private final @Nullable AccentTheme theme;

    public ClientRowTooltip(RichTooltips.RowTooltip tooltip) {
        this.row = tooltip.row();
        this.theme = tooltip.theme();
    }

    @Override
    public int getHeight(Font font) {
        return switch (row) {
            case TooltipLayout.Bar _,TooltipLayout.FluidBar _ -> LINE + BAR + 1;
            default -> LINE;
        };
    }

    @Override
    public int getWidth(Font font) {
        return switch (row) {
            case TooltipLayout.Text text -> font.width(text.text());
            case TooltipLayout.IconLine line -> iconLineWidth(font.width(line.text()));
            case TooltipLayout.Pair pair -> pairWidth(font.width(pair.label()), font.width(pair.value()));
            case TooltipLayout.Bar bar -> Math.max(MIN_BAR, font.width(bar.text()));
            case TooltipLayout.FluidBar bar -> Math.max(MIN_BAR, font.width(bar.text()));
            case TooltipLayout.Tier tier -> pairWidth(font.width(tier.label()), pipsWidth(tier.max()));
            case TooltipLayout.Header header -> font.width(header.text()) + 12;
            case TooltipLayout.Hint hint -> KeyHints.width(font, hint.detail());
        };
    }

    /** The width of an icon and a line of {@code textWidth}. */
    static int iconLineWidth(int textWidth) {
        return TooltipIcon.SIZE + ICON_GAP + textWidth;
    }

    /** The width of an icon, a label and a value with at least {@link #VALUE_GAP} between them. */
    static int pairWidth(int labelWidth, int valueWidth) {
        return iconLineWidth(labelWidth) + VALUE_GAP + valueWidth;
    }

    /** The width of {@code count} pips, one pixel apart. */
    static int pipsWidth(int count) {
        return count * (PIP + 1) - 1;
    }

    /**
     * How many of {@code inner} pixels a bar fills for {@code value} of {@code max}: clamped, 0 for nothing, at least
     * one pixel for anything.
     */
    static int fill(int inner, long value, long max) {
        if (max <= 0 || value <= 0 || inner <= 0) {
            return 0;
        }
        if (value >= max) {
            return inner;
        }
        return Math.max(1, (int) (inner * (double) value / max));
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor graphics) {
        switch (row) {
            case TooltipLayout.Text text -> graphics.text(font, text.text(), x, y, -1, true);
            case TooltipLayout.IconLine line -> {
                icon(graphics, line.icon(), x, y);
                graphics.text(font, line.text(), x + TooltipIcon.SIZE + ICON_GAP, y, -1, true);
            }
            case TooltipLayout.Pair pair -> {
                icon(graphics, pair.icon(), x, y);
                graphics.text(font, pair.label(), x + TooltipIcon.SIZE + ICON_GAP, y, 0xFFAAAAAA, true);
                graphics.text(font, pair.value(), x + width - font.width(pair.value()), y, -1, true);
            }
            case TooltipLayout.Bar bar -> {
                graphics.text(font, bar.text(), x, y, -1, true);
                drawBar(graphics, bar.kind(), x, y + LINE, width, bar.value(), bar.max());
            }
            case TooltipLayout.FluidBar bar -> {
                graphics.text(font, bar.text(), x, y, -1, true);
                drawFluidBar(graphics, bar, x, y + LINE, width);
            }
            case TooltipLayout.Tier tier -> {
                graphics.text(font, tier.label(), x, y, 0xFFAAAAAA, true);
                int pipX = x + width - pipsWidth(tier.max());
                int lit = theme != null ? theme.barTop() : TooltipBar.STORAGE.argb();
                for (int i = 0; i < tier.max(); i++) {
                    int px = pipX + i * (PIP + 1);
                    graphics.fill(px, y + 1, px + PIP, y + 1 + PIP, i < tier.tier() ? lit : PIP_OFF);
                }
            }
            case TooltipLayout.Header header -> {
                graphics.text(font, header.text(), x, y, HEADER_TEXT, false);
                int lineX = x + font.width(header.text()) + 4;
                if (lineX < x + width) {
                    graphics.horizontalLine(lineX, x + width - 1, y + 4, HAIRLINE);
                }
            }
            case TooltipLayout.Hint hint -> KeyHints.draw(graphics, font, hint.detail(), x, y);
        }
    }

    private static void icon(GuiGraphicsExtractor graphics, TooltipIcon icon, int x, int y) {
        for (int r = 0; r < TooltipIcon.SIZE; r++) {
            for (int c = 0; c < TooltipIcon.SIZE; c++) {
                if (icon.pixel(c, r)) {
                    graphics.fill(x + c, y + r, x + c + 1, y + r + 1, icon.argb());
                }
            }
        }
    }

    private void drawBar(GuiGraphicsExtractor graphics, TooltipBar kind, int x, int y, int width, long value,
            long max) {
        track(graphics, x, y, width);
        int inner = width - 2;
        int filled = fill(inner, value, max);
        int colour = kind == TooltipBar.PROGRESS && theme != null ? theme.barTop() : kind.argb();
        if (filled > 0) {
            graphics.fill(x + 1, y + 1, x + 1 + filled, y + BAR - 1, colour);
        }
        if (kind.segmented()) {
            for (int gap = x + 7; gap < x + width - 1; gap += 7) {
                graphics.fill(gap, y + 1, gap + 1, y + BAR - 1, SEGMENT_GAP);
            }
        }
    }

    private static void drawFluidBar(GuiGraphicsExtractor graphics, TooltipLayout.FluidBar bar, int x, int y,
            int width) {
        track(graphics, x, y, width);
        int filled = fill(width - 2, bar.amount(), bar.capacity());
        if (filled <= 0 || bar.fluid().isSame(Fluids.EMPTY)) {
            return;
        }
        FluidLook look = FluidLook.get();
        TextureAtlasSprite sprite = look.sprite(bar.fluid());
        int tint = look.tint(bar.fluid());
        int left = x + 1;
        int right = left + filled;
        graphics.enableScissor(left, y + 1, right, y + BAR - 1);
        try {
            for (int tileX = left; tileX < right; tileX += 16) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, tileX, y + 1, 16, 16, tint);
            }
        } finally {
            graphics.disableScissor();
        }
    }

    private static void track(GuiGraphicsExtractor graphics, int x, int y, int width) {
        graphics.fill(x, y, x + width, y + BAR, BAR_OUTLINE);
        graphics.fill(x + 1, y + 1, x + width - 1, y + BAR - 1, BAR_TRACK);
    }

    /** "Hold [Shift] for details": the hint's text split around the boxed key name, cached per language. */
    static final class KeyHints {
        private static final Map<TooltipDetail, Component[]> PARTS = new EnumMap<>(TooltipDetail.class);
        private static @Nullable Language language;

        private KeyHints() {
        }

        static int width(Font font, TooltipDetail detail) {
            Component[] parts = parts(detail);
            return font.width(parts[0]) + font.width(parts[1]) + 4 + font.width(parts[2]);
        }

        static void draw(GuiGraphicsExtractor graphics, Font font, TooltipDetail detail, int x, int y) {
            Component[] parts = parts(detail);
            graphics.text(font, parts[0], x, y, HINT_TEXT, false);
            int keyX = x + font.width(parts[0]);
            int keyWidth = font.width(parts[1]) + 4;
            graphics.fill(keyX, y - 1, keyX + keyWidth, y + 9, KEY_EDGE);
            graphics.fill(keyX + 1, y, keyX + keyWidth - 1, y + 8, KEY_FILL);
            graphics.text(font, parts[1], keyX + 2, y, 0xFFFFFFFF, false);
            graphics.text(font, parts[2], keyX + keyWidth, y, HINT_TEXT, false);
        }

        // Identity on purpose: a language reload makes a new Language object.
        @SuppressWarnings("ReferenceEquality")
        private static Component[] parts(TooltipDetail detail) {
            Language current = Language.getInstance();
            if (current != language) {
                language = current;
                PARTS.clear();
            }
            Component[] parts = PARTS.get(detail);
            if (parts == null) {
                parts = split(current.getOrDefault(detail.hintKey()), current.getOrDefault(detail.keyNameKey()));
                PARTS.put(detail, parts);
            }
            return parts;
        }

        /** The text before the key, the key's name and the text after it; a pattern without "%s" puts the key last. */
        static Component[] split(String pattern, String key) {
            int at = pattern.indexOf("%s");
            int skip = 2;
            if (at < 0) {
                at = pattern.indexOf("%1$s");
                skip = 4;
            }
            if (at < 0) {
                return new Component[]{Component.literal(pattern + " "), Component.literal(key), Component.empty()};
            }
            return new Component[]{Component.literal(pattern.substring(0, at)), Component.literal(key),
                    Component.literal(pattern.substring(at + skip))};
        }
    }
}
