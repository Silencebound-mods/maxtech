package dev.silencebound.maxtech.lib.client.tooltip;

import dev.silencebound.maxtech.lib.api.client.gui.FluidLook;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.api.text.TooltipBar;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipChip;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import dev.silencebound.maxtech.lib.api.text.TooltipStack;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.RenderPipelines;
import dev.silencebound.maxtech.lib.shim.client.gui.TooltipWidths;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * Draws one {@link RichTooltips.RowTooltip} row: icon lines, label and value pairs with the value on the right edge,
 * bars under a line, tier pips, content previews, tags, meters, chips, drops, requirements, group headers with a
 * hairline and the key hint, and the difference to a compared item after a row's value. Everything is drawn in
 * {@link #renderImage}, which gets the tooltip's full width, so values and bars reach the right edge. Vanilla builds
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
    /** The space before a compared difference. */
    static final int DIFF_GAP = 4;
    /** A preview cell's bevel and face, as vanilla's slots. */
    static final int CELL_DARK = 0xFF373737;
    static final int CELL_LIGHT = 0xFFFFFFFF;
    static final int CELL_FACE = 0xFF8B8B8B;
    /** A tag: 11 high with one pixel below it, its text 5 in from the left. */
    static final int TAG = 12;
    static final int TAG_BOX = 11;
    static final int TAG_PAD = 5;
    /** A tag's and a chip's fill: their colour darkened to this many hundredths. */
    static final int TAG_FILL = 22;
    static final int CHIP_FILL = 28;
    /** A meter cell: 3 by 5, one pixel apart; the value sits {@link #ICON_GAP} + 1 before the cells. */
    static final int METER_CELL = 3;
    static final int METER_STEP = 4;
    static final int METER_GAP = 4;
    /** A chip row: two pixels above and below chips 11 high, two apart. */
    static final int CHIP_ROW = 15;
    static final int CHIP_BOX = 11;
    static final int CHIP_MARGIN = 2;
    static final int CHIP_SPACING = 2;
    /** A chip's glyph takes the glyph and three pixels before the text. */
    static final int CHIP_ICON = TooltipIcon.SIZE + ICON_GAP;
    /** A drop: an 18 pixel slot, its name 3 pixels after it; the chance bar and its percent fill the second line. */
    static final int DROP = 18;
    static final int DROP_TEXT = DROP + 3;
    /** The narrowest a drop's chance bar and percent together are. */
    static final int DROP_MIN_CHANCE = 56;
    /** The space between the chance bar and its percent. */
    static final int CHANCE_GAP = 4;
    /** A chance bar: 4 high with its outline, from 11 below the row's top. */
    static final int CHANCE_BAR = 4;
    static final int CHANCE_BAR_Y = 11;
    static final int CHANCE_TEXT_Y = 10;
    static final int SLOT_EDGE = 0xFF3A4048;
    static final int SLOT_FACE = 0xFF1A1D21;
    /** The gap above a header row, as in the mockup, unless it is the tooltip's first row. */
    static final int HEADING_GAP = 3;
    /** A row width limit meaning "the screen's" ({@link #maxWidth(int)} of the GUI-scaled width). */
    static final int SCREEN = -1;
    static final int DROP_AMOUNT = 0xFFAAAAAA;
    /** A drop's chance below 1 in amber, a certain one in green. */
    static final int CHANCE_SOME = 0xFFF0AA3C;
    static final int CHANCE_SURE = 0xFF5CE08A;

    private final TooltipLayout.Row row;
    private final @Nullable AccentTheme theme;
    private final @Nullable Component diff;
    private final boolean first;

    public ClientRowTooltip(RichTooltips.RowTooltip tooltip) {
        this.row = tooltip.row();
        this.theme = tooltip.theme();
        this.diff = tooltip.diff();
        this.first = tooltip.first();
    }

    @Override
    public int getHeight() {
        return switch (row) {
            case TooltipLayout.Bar bar -> LINE + BAR + 1;
            case TooltipLayout.FluidBar fluidBar -> LINE + BAR + 1;
            case TooltipLayout.Preview preview -> PreviewGrid.height(preview.stacks().size(), preview.more() != null);
            case TooltipLayout.Tag tag -> TAG;
            case TooltipLayout.Chips chips -> CHIP_ROW;
            case TooltipLayout.Drop drop -> DROP;
            case TooltipLayout.Heading heading -> LINE + headingTop(first);
            default -> LINE;
        };
    }

    @Override
    public int getWidth(Font font) {
        return width(font, SCREEN);
    }

    /**
     * The row's width, its drop names and requirements cut to fit {@code maxWidth} ({@link #SCREEN} for the screen's
     * limit); the real {@link #getWidth} path with the screen given, for tests.
     */
    int width(Font font, int maxWidth) {
        Component difference = diff;
        int own = ownWidth(font, maxWidth);
        return difference == null ? own : own + DIFF_GAP + font.width(difference);
    }

    private int ownWidth(Font font, int maxWidth) {
        return switch (row) {
            case TooltipLayout.Text text -> font.width(text.text());
            case TooltipLayout.IconLine line -> iconLineWidth(font.width(line.text()));
            case TooltipLayout.Pair pair -> pairWidth(font.width(pair.label()), font.width(pair.value()));
            case TooltipLayout.Bar bar -> Math.max(MIN_BAR, font.width(bar.text()));
            case TooltipLayout.FluidBar bar -> Math.max(MIN_BAR, font.width(bar.text()));
            case TooltipLayout.Tier tier -> pairWidth(font.width(tier.label()), pipsWidth(tier.max()));
            case TooltipLayout.Preview preview -> {
                Component more = preview.more();
                int grid = PreviewGrid.width(preview.stacks().size());
                yield more == null ? grid : Math.max(grid, font.width(more));
            }
            case TooltipLayout.Tag tag -> tagWidth(font.width(tag.text()));
            case TooltipLayout.Meter meter -> {
                Component value = meter.value();
                yield meterWidth(font.width(meter.label()), value == null ? -1 : font.width(value), meter.cells());
            }
            case TooltipLayout.Chips chips -> {
                int w = -CHIP_SPACING;
                for (TooltipChip chip : chips.chips()) {
                    w += chipWidth(font.width(chip.text()), chip.icon().isPresent()) + CHIP_SPACING;
                }
                yield w;
            }
            case TooltipLayout.Drop drop ->
                dropWidth(font.width(dropName(font, drop, maxWidth)), font.width(drop.amount()), drop.chance() != null);
            case TooltipLayout.Check check -> iconLineWidth(font.width(checkText(font, check, maxWidth)));
            case TooltipLayout.Header header -> headerWidth(font.width(header.text()));
            case TooltipLayout.Heading heading -> headerWidth(font.width(heading.text()));
            case TooltipLayout.Hint hint -> KeyHints.width(font, hint.detail());
        };
    }

    /** How far below its row's top a header row draws: its gap above, none for the tooltip's first row. */
    static int headingTop(boolean first) {
        return first ? 0 : HEADING_GAP;
    }

    /** The width of a header of text {@code textWidth} wide: 12 px more, room for the start of its hairline. */
    static int headerWidth(int textWidth) {
        return textWidth + 12;
    }

    /** The width of an icon and a line of {@code textWidth}. */
    static int iconLineWidth(int textWidth) {
        return TooltipIcon.SIZE + ICON_GAP + textWidth;
    }

    /** The width of an icon, a label and a value with at least {@link #VALUE_GAP} between them. */
    static int pairWidth(int labelWidth, int valueWidth) {
        return iconLineWidth(labelWidth) + VALUE_GAP + valueWidth;
    }

    /** The width of a tag with text {@code textWidth} wide. */
    static int tagWidth(int textWidth) {
        return textWidth + 2 * TAG_PAD;
    }

    /** The width of {@code cells} meter cells. */
    static int cellsWidth(int cells) {
        return cells * METER_STEP - (METER_STEP - METER_CELL);
    }

    /** The width of a meter: label, {@link #VALUE_GAP}, the value (-1 for none) and its gap, then the cells. */
    static int meterWidth(int labelWidth, int valueWidth, int cells) {
        int value = valueWidth < 0 ? 0 : valueWidth + METER_GAP;
        return labelWidth + VALUE_GAP + value + cellsWidth(cells);
    }

    /** The width of a chip with text {@code textWidth} wide: frame, two pixels of fill each side, glyph. */
    static int chipWidth(int textWidth, boolean icon) {
        return 6 + (icon ? CHIP_ICON : 0) + textWidth;
    }

    /**
     * The width of a drop: the slot and its gap, then the name, {@link #VALUE_GAP} and the amount, or with a chance at
     * least {@link #DROP_MIN_CHANCE} for its bar and percent.
     */
    static int dropWidth(int nameWidth, int amountWidth, boolean chance) {
        return DROP_TEXT + Math.max(nameWidth + VALUE_GAP + amountWidth, chance ? DROP_MIN_CHANCE : 0);
    }

    /**
     * The widest a drop or requirement row may be on a screen {@code screenWidth} wide: the same limit that keeps a
     * card's text beside the cursor (half the screen, less 20 pixels of offset and margin), at least
     * {@link ClientCardTooltip#MIN_TEXT_WIDTH}.
     */
    static int maxWidth(int screenWidth) {
        return Math.max(ClientCardTooltip.MIN_TEXT_WIDTH, screenWidth / 2 - 20);
    }

    /** The room a drop's name has in a row of at most {@code maxWidth}, beside its amount. */
    static int dropNameRoom(int maxWidth, int amountWidth) {
        return maxWidth - DROP_TEXT - VALUE_GAP - amountWidth;
    }

    /** The room a requirement's text has in a row of at most {@code maxWidth}, beside its glyph. */
    static int checkRoom(int maxWidth) {
        return maxWidth - iconLineWidth(0);
    }

    /** {@code text} cut to {@code room} pixels with an ellipsis ({@link TextFit}), as it is when it already fits. */
    static Component fit(Font font, Component text, int room) {
        if (font.width(text) <= room) {
            return text;
        }
        return Component.literal(TextFit.fit(text.getString(), Math.max(0, room), font::width))
                .withStyle(text.getStyle());
    }

    /** {@code maxWidth}, or the screen's limit for {@link #SCREEN}. */
    private static int limit(int maxWidth) {
        return maxWidth == SCREEN ? maxWidth(Minecraft.getInstance().getWindow().getGuiScaledWidth()) : maxWidth;
    }

    private static Component dropName(Font font, TooltipLayout.Drop drop, int maxWidth) {
        return fit(font, drop.name(), dropNameRoom(limit(maxWidth), font.width(drop.amount())));
    }

    private static Component checkText(Font font, TooltipLayout.Check check, int maxWidth) {
        return fit(font, check.text(), checkRoom(limit(maxWidth)));
    }

    /** The width of a drop's chance bar, outline included, in a row {@code width} wide before a percent. */
    static int chanceBarWidth(int width, int percentWidth) {
        return width - DROP_TEXT - percentWidth - CHANCE_GAP;
    }

    /**
     * How many of {@code inner} pixels a chance bar fills for {@code share} (0 to 1): rounded, at least one for any.
     */
    static int chanceFill(int inner, double share) {
        if (share <= 0 || inner <= 0) {
            return 0;
        }
        return Math.clamp(Math.round(inner * share), 1, inner);
    }

    /** A drop's chance colour: amber below 1, green when certain. */
    static int chanceColour(double share) {
        return share < 1 ? CHANCE_SOME : CHANCE_SURE;
    }

    /** The colour a requirement's text is drawn in where it has none of its own: dimmed when met. */
    static int checkColour(boolean met) {
        return 0xFF000000 | (met ? TooltipBuilder.MET_TEXT : TooltipBuilder.UNMET_TEXT);
    }

    /** {@code argb} with each colour channel scaled to {@code hundredths} / 100, opaque. */
    static int darken(int argb, int hundredths) {
        int r = ((argb >> 16) & 0xFF) * hundredths / 100;
        int g = ((argb >> 8) & 0xFF) * hundredths / 100;
        int b = (argb & 0xFF) * hundredths / 100;
        return 0xFF000000 | r << 16 | g << 8 | b;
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
    public void renderImage(Font font, int x, int y, GuiGraphics portGraphics) {
        int width = TooltipWidths.atLeast(getWidth(font));
        GuiGraphicsExtractor graphics = GuiGraphicsExtractor.of(portGraphics);
        switch (row) {
            case TooltipLayout.Text text -> {
                graphics.text(font, text.text(), x, y, -1, true);
                drawDiff(graphics, font, x + font.width(text.text()), y);
            }
            case TooltipLayout.IconLine line -> {
                icon(graphics, line.icon(), x, y);
                int textX = x + TooltipIcon.SIZE + ICON_GAP;
                graphics.text(font, line.text(), textX, y, -1, true);
                drawDiff(graphics, font, textX + font.width(line.text()), y);
            }
            case TooltipLayout.Pair pair -> {
                icon(graphics, pair.icon(), x, y);
                graphics.text(font, pair.label(), x + TooltipIcon.SIZE + ICON_GAP, y, 0xFFAAAAAA, true);
                Component difference = diff;
                int right = x + width;
                if (difference != null) {
                    right -= font.width(difference);
                    graphics.text(font, difference, right, y, -1, true);
                    right -= DIFF_GAP;
                }
                graphics.text(font, pair.value(), right - font.width(pair.value()), y, -1, true);
            }
            case TooltipLayout.Bar bar -> {
                graphics.text(font, bar.text(), x, y, -1, true);
                drawDiff(graphics, font, x + font.width(bar.text()), y);
                drawBar(graphics, bar.kind(), x, y + LINE, width, bar.value(), bar.max());
            }
            case TooltipLayout.FluidBar bar -> {
                graphics.text(font, bar.text(), x, y, -1, true);
                drawDiff(graphics, font, x + font.width(bar.text()), y);
                drawFluidBar(graphics, bar, x, y + LINE, width);
            }
            case TooltipLayout.Preview preview -> drawPreview(graphics, font, preview, x, y);
            case TooltipLayout.Tier tier -> {
                graphics.text(font, tier.label(), x, y, 0xFFAAAAAA, true);
                drawDiff(graphics, font, x + font.width(tier.label()), y);
                int pipX = x + width - pipsWidth(tier.max());
                int lit = theme != null ? theme.barTop() : TooltipBar.STORAGE.argb();
                for (int i = 0; i < tier.max(); i++) {
                    int px = pipX + i * (PIP + 1);
                    graphics.fill(px, y + 1, px + PIP, y + 1 + PIP, i < tier.tier() ? lit : PIP_OFF);
                }
            }
            case TooltipLayout.Tag tag -> {
                int w = tagWidth(font.width(tag.text()));
                graphics.fill(x, y, x + w, y + TAG_BOX, tag.argb());
                graphics.fill(x + 1, y + 1, x + w - 1, y + TAG_BOX - 1, darken(tag.argb(), TAG_FILL));
                graphics.text(font, tag.text(), x + TAG_PAD, y + 2, tag.argb(), false);
            }
            case TooltipLayout.Meter meter -> drawMeter(graphics, font, meter, x, y, width);
            case TooltipLayout.Chips chips -> {
                int chipX = x;
                for (TooltipChip chip : chips.chips()) {
                    chipX += drawChip(graphics, font, chip, chipX, y + CHIP_MARGIN) + CHIP_SPACING;
                }
            }
            case TooltipLayout.Drop drop -> drawDrop(graphics, font, drop, x, y, width);
            case TooltipLayout.Check check -> {
                icon(graphics, check.met() ? TooltipIcon.TICK : TooltipIcon.CROSS, x, y);
                graphics.text(font, checkText(font, check, SCREEN), x + TooltipIcon.SIZE + ICON_GAP, y,
                        checkColour(check.met()), true);
            }
            case TooltipLayout.Header header -> drawHeader(graphics, font, header.text(), x, y, width);
            case TooltipLayout.Heading heading ->
                drawHeader(graphics, font, heading.text(), x, y + headingTop(first), width);
            case TooltipLayout.Hint hint -> KeyHints.draw(graphics, font, hint.detail(), x, y);
        }
    }

    private static void drawHeader(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int width) {
        graphics.text(font, text, x, y, HEADER_TEXT, false);
        int lineX = x + font.width(text) + 4;
        if (lineX < x + width) {
            graphics.horizontalLine(lineX, x + width - 1, y + 4, HAIRLINE);
        }
    }

    private void drawMeter(GuiGraphicsExtractor graphics, Font font, TooltipLayout.Meter meter, int x, int y,
            int width) {
        graphics.text(font, meter.label(), x, y, 0xFFAAAAAA, true);
        int cellsX = x + width - cellsWidth(meter.cells());
        for (int i = 0; i < meter.cells(); i++) {
            int cx = cellsX + i * METER_STEP;
            graphics.fill(cx, y + 1, cx + METER_CELL, y + 1 + PIP, i < meter.lit() ? meter.argb() : PIP_OFF);
        }
        int right = cellsX - METER_GAP;
        Component value = meter.value();
        if (value != null) {
            right -= font.width(value);
            graphics.text(font, value, right, y, -1, true);
            right -= METER_GAP;
        }
        Component difference = diff;
        if (difference != null) {
            graphics.text(font, difference, right - font.width(difference), y, -1, true);
        }
    }

    private static void drawDrop(GuiGraphicsExtractor graphics, Font font, TooltipLayout.Drop drop, int x, int y,
            int width) {
        graphics.fill(x, y, x + DROP, y + DROP, SLOT_EDGE);
        graphics.fill(x + 1, y + 1, x + DROP - 1, y + DROP - 1, SLOT_FACE);
        ItemStack icon = drop.icon();
        if (icon != null) {
            graphics.item(icon, x + 1, y + 1);
        }
        graphics.text(font, dropName(font, drop, SCREEN), x + DROP_TEXT, y + 1, -1, true);
        int right = x + width;
        graphics.text(font, drop.amount(), right - font.width(drop.amount()), y + 1, DROP_AMOUNT, true);
        Component chance = drop.chance();
        if (chance == null) {
            return;
        }
        int colour = chanceColour(drop.share());
        int percentWidth = font.width(chance);
        graphics.text(font, chance, right - percentWidth, y + CHANCE_TEXT_Y, colour, true);
        int barX = x + DROP_TEXT;
        int barWidth = chanceBarWidth(width, percentWidth);
        int barY = y + CHANCE_BAR_Y;
        graphics.fill(barX, barY, barX + barWidth, barY + CHANCE_BAR, BAR_OUTLINE);
        graphics.fill(barX + 1, barY + 1, barX + barWidth - 1, barY + CHANCE_BAR - 1, BAR_TRACK);
        int filled = chanceFill(barWidth - 2, drop.share());
        if (filled > 0) {
            graphics.fill(barX + 1, barY + 1, barX + 1 + filled, barY + CHANCE_BAR - 1, colour);
        }
    }

    /** Draws {@code chip} with its top left at ({@code x}, {@code y}) and returns its width. */
    private static int drawChip(GuiGraphicsExtractor graphics, Font font, TooltipChip chip, int x, int y) {
        TooltipIcon glyph = chip.icon().orElse(null);
        int w = chipWidth(font.width(chip.text()), glyph != null);
        int argb = chip.argb();
        graphics.fill(x, y, x + w, y + CHIP_BOX, argb);
        // The glyph keeps one pixel of fill between it and the frame, so it doesn't run into the edge.
        graphics.fill(x + 1, y + 1, x + w - 1, y + CHIP_BOX - 1, darken(argb, CHIP_FILL));
        int textX = x + 3;
        if (glyph != null) {
            icon(graphics, glyph, argb, textX, y + 2);
            textX += CHIP_ICON;
        }
        graphics.text(font, chip.text(), textX, y + 2, argb, false);
        return w;
    }

    /** The compared difference after a row's text ending at {@code textEnd}; nothing without one. */
    private void drawDiff(GuiGraphicsExtractor graphics, Font font, int textEnd, int y) {
        Component difference = diff;
        if (difference != null) {
            graphics.text(font, difference, textEnd + DIFF_GAP, y, -1, true);
        }
    }

    private static void drawPreview(GuiGraphicsExtractor graphics, Font font, TooltipLayout.Preview preview, int x,
            int y) {
        int count = preview.stacks().size();
        for (int i = 0; i < count; i++) {
            TooltipStack stack = preview.stacks().get(i);
            int cellX = x + PreviewGrid.x(i);
            int cellY = y + PreviewGrid.y(i);
            int size = PreviewGrid.CELL;
            graphics.fill(cellX, cellY, cellX + size, cellY + size, CELL_DARK);
            graphics.fill(cellX + 1, cellY + 1, cellX + size, cellY + size, CELL_LIGHT);
            graphics.fill(cellX + 1, cellY + 1, cellX + size - 1, cellY + size - 1, CELL_FACE);
            String label = PreviewGrid.label(stack);
            if (stack.isFluid()) {
                drawFluidCell(graphics, stack.fluid(), cellX + 1, cellY + 1);
                // Where vanilla puts a stack's count: right-aligned on the icon's bottom edge.
                graphics.text(font, label, cellX + size - 1 - font.width(label), cellY + 10, 0xFFFFFFFF, true);
            } else {
                graphics.item(stack.icon(), cellX + 1, cellY + 1);
                graphics.itemDecorations(font, stack.icon(), cellX + 1, cellY + 1, label);
            }
        }
        Component more = preview.more();
        if (more != null) {
            graphics.text(font, more, x, y + 1 + PreviewGrid.rows(count) * PreviewGrid.CELL + 1, -1, true);
        }
    }

    private static void drawFluidCell(GuiGraphicsExtractor graphics, Fluid fluid, int x, int y) {
        if (fluid.isSame(Fluids.EMPTY)) {
            return;
        }
        FluidLook look = FluidLook.get();
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, look.sprite(fluid), x, y, 16, 16, look.tint(fluid));
    }

    private static void icon(GuiGraphicsExtractor graphics, TooltipIcon icon, int x, int y) {
        icon(graphics, icon, icon.argb(), x, y);
    }

    private static void icon(GuiGraphicsExtractor graphics, TooltipIcon icon, int argb, int x, int y) {
        for (int r = 0; r < TooltipIcon.SIZE; r++) {
            for (int c = 0; c < TooltipIcon.SIZE; c++) {
                if (icon.pixel(c, r)) {
                    graphics.fill(x + c, y + r, x + c + 1, y + r + 1, argb);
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
