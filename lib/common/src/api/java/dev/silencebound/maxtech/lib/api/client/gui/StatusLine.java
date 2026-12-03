package dev.silencebound.maxtech.lib.api.client.gui;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractButton;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.InputWithModifiers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * One line that says what a screen is waiting on (audit X1, 2026-12-03): a strip in the state's colour, the main
 * blocker's text, a count after it that is never cut, and a chevron when there are details. A click opens the details
 * as a {@link Popover} list under the line, one {@link Accent#ROW} high row per thing the line stands for, with a
 * right-aligned detail per row; a click on a row selects what it names ({@link Model#select}) and closes the list. It
 * replaces reasons that only showed in hover tooltips. What the line says comes from its {@link Model}, read every
 * frame; the line's own drawing allocates nothing, so the model should hand out components it keeps. The line is
 * {@link Accent#ROW} high by default. Client thread only.
 */
@ApiStatus.Experimental
public class StatusLine extends ExtractButton {
    /** The state strip's width on the left. */
    public static final int STRIP = 2;
    /** Where the text starts, after the strip and a gap. */
    public static final int TEXT_X = STRIP + 4;
    /** Room right of the text and around the count and the chevron. */
    public static final int PAD = 4;
    /** The chevron's width. */
    public static final int CHEVRON = 5;

    private static final Icon CHEVRON_DOWN = Icon.glyph("#...#", ".#.#.", "..#..");
    private static final Icon CHEVRON_UP = Icon.glyph("..#..", ".#.#.", "#...#");

    /** What the line shows. Read every frame on the client thread. */
    public interface Model {
        /** The state: its colour fills the strip ({@link #colour}). */
        AccentStatus tone();

        /** The strip's colour; the tone's by default, a mod's own status colours otherwise. */
        default int colour() {
            return tone().colour();
        }

        /** The main text ("2 steps waiting: no free machine"); empty draws nothing. */
        Component text();

        /** How many things the line stands for, drawn after the text as {@code (n)} when above 0. */
        default int count() {
            return 0;
        }

        /** How many detail rows the line opens to; 0 makes it a plain line that does not open. */
        default int rows() {
            return 0;
        }

        /** Detail row {@code index}'s text. */
        default Component row(int index) {
            return Component.empty();
        }

        /** Detail row {@code index}'s right-aligned note ("no free machine"); empty for none. */
        default Component detail(int index) {
            return Component.empty();
        }

        /** The player clicked detail row {@code index}: select what it names. Does nothing by default. */
        default void select(int index) {
        }
    }

    private final Model model;
    private AccentTheme theme = AccentTheme.LIB;
    private final Motion.Fade hover = new Motion.Fade();
    private @Nullable PopoverList list;
    /** The count the count text was built for. */
    private int countShown = Integer.MIN_VALUE;
    private String countText = "";

    /** A line at ({@code x}, {@code y}) showing {@code model}. */
    public StatusLine(int x, int y, int width, int height, Model model) {
        super(x, y, width, height, Component.empty());
        this.model = model;
    }

    /** A line {@link Accent#ROW} high. */
    public StatusLine(int x, int y, int width, Model model) {
        this(x, y, width, Accent.ROW, model);
    }

    /** Draws the line in {@code theme}'s colours instead of Lib's cyan. */
    public StatusLine theme(AccentTheme theme) {
        this.theme = theme;
        return this;
    }

    /** The count as drawn after the text: {@code "(n)"}, or empty for 0 and less. */
    public static String countText(int count) {
        return count > 0 ? "(" + count + ")" : "";
    }

    /** Whether a line with {@code rows} detail rows opens on a click. */
    public static boolean expandable(int rows) {
        return rows > 0;
    }

    /**
     * How wide the main text may be on a line {@code width} wide whose count text is {@code countWidth} wide, with or
     * without the chevron: the count and the chevron are never cut, the text gives way.
     */
    public static int textRoom(int width, int countWidth, boolean chevron) {
        int right = PAD + (countWidth > 0 ? countWidth + PAD : 0) + (chevron ? CHEVRON + PAD : 0);
        return Math.max(0, width - TEXT_X - right);
    }

    /** Whether the details are open. */
    public boolean isOpen() {
        PopoverList open = list;
        return open != null && Popover.isOpen(open);
    }

    @Override
    public void onPress(InputWithModifiers input) {
        if (isOpen()) {
            Popover.close();
            return;
        }
        if (!expandable(model.rows())) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        PopoverList opened = PopoverList.under(new Details(), theme, getX(), getY(), height, width,
                minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight(), 0);
        list = opened;
        Popover.open(opened);
    }

    /** The detail rows. */
    private final class Details implements PopoverList.Rows {
        @Override
        public int count() {
            return model.rows();
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int index, int x, int y, int width, boolean hovered,
                int mouseX, int mouseY) {
            AccentTheme look = Accent.theme(theme);
            int textY = y + (Accent.ROW - Accent.textHeight(font)) / 2;
            Component detail = model.detail(index);
            int detailWidth = Math.min(TextScale.width(font, detail), width / 2);
            if (detailWidth > 0) {
                Accent.text(graphics, font, detail, x + width - PAD - detailWidth, textY, detailWidth,
                        Accent.palette().dim(), mouseX, mouseY);
            }
            int room = width - TEXT_X - PAD - (detailWidth > 0 ? detailWidth + PAD : 0);
            Accent.text(graphics, font, model.row(index), x + TEXT_X, textY, room,
                    hovered ? look.heading() : look.text(), mouseX, mouseY);
        }

        @Override
        public boolean pick(int index) {
            model.select(index);
            return false;
        }
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        Font font = Minecraft.getInstance().font;
        Palette palette = Accent.palette();
        AccentTheme look = Accent.theme(theme);
        int count = model.count();
        if (count != countShown) {
            countShown = count;
            countText = countText(count);
        }
        boolean chevron = expandable(model.rows());
        active = chevron;
        boolean open = isOpen();
        float lit = open ? 1.0F : hover.update(chevron && isHovered(), Motion.now(), Motion.level());
        int x = getX();
        int y = getY();
        graphics.fill(x, y, x + width, y + height, lit > 0 ? Accent.faceEdge(lit, theme) : palette.slotEdge());
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, palette.slot());
        graphics.fill(x, y, x + STRIP, y + height, model.colour());
        int textY = y + (height - Accent.textHeight(font)) / 2;
        int countWidth = countText.isEmpty() ? 0 : TextScale.width(font, countText);
        int room = textRoom(width, countWidth, chevron);
        Component text = model.text();
        Accent.text(graphics, font, text, x + TEXT_X, textY, room, look.text(), mouseX, mouseY);
        int right = x + width - PAD - (chevron ? CHEVRON + PAD : 0);
        if (countWidth > 0) {
            // Right after the text when it fits, so the count reads as part of it; never cut.
            int textEnd = x + TEXT_X + Math.min(room, TextScale.width(font, text)) + PAD;
            TextScale.text(graphics, font, countText, Math.min(textEnd, right - countWidth), textY, palette.dim(),
                    false);
        }
        if (chevron) {
            Icon icon = open ? CHEVRON_UP : CHEVRON_DOWN;
            icon.draw(graphics, x + width - PAD - CHEVRON, y + (height - icon.height()) / 2, look.accent());
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }

    @Override
    public Component getMessage() {
        return model.text();
    }
}
