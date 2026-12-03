package dev.silencebound.maxtech.lib.api.client.gui;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractButton;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.InputWithModifiers;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonInfo;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A choice among a few options that shows the current one and opens the whole list on a click (audit X2, 2026-12-03):
 * the list marks the current option with a tick and one more click picks. It replaces buttons that cycle on each click.
 * The wheel over the closed face still steps through the options, wrapping like vanilla's cycle buttons, and a right
 * click steps back. Options are indices {@code 0} to {@code count - 1}; the current one and the count are read every
 * frame; the face's text is rebuilt when the current option or its text changes (the text is looked at a few times a
 * second) and the list's texts are built when it opens, so drawing allocates nothing. The list opens as a
 * {@link Popover} under the face (over it near the bottom of the screen), at least as wide as the face, and shows at
 * most eight rows ({@value #LIST_MAX_HEIGHT} px), scrolling the rest. Client thread only.
 */
@ApiStatus.Experimental
public class AccentDropdown extends ExtractButton {
    /** Room left of the face's text and right of the chevron. */
    public static final int PAD = 4;
    /** The chevron's width, and the gap before it. */
    public static final int CHEVRON = 5;
    /** Where an option's text starts in the list, after the tick's column. */
    public static final int LIST_TEXT_X = 12;
    /** The open list's largest height: eight 12 px rows and the 1 px edges. */
    public static final int LIST_MAX_HEIGHT = 8 * Accent.ROW + 2;

    private static final long TEXT_RECHECK_MS = 250;

    private static final Icon CHEVRON_ICON = Icon.glyph("#...#", ".#.#.", "..#..");
    private static final Icon TICK = Icon.glyph("....#", "...#.", "#.#..", ".#...");

    private final IntSupplier count;
    private final IntSupplier current;
    private final IntFunction<Component> option;
    private final IntConsumer pick;
    private final Component caption;
    private BooleanSupplier enabled = () -> true;
    private AccentTheme theme = AccentTheme.LIB;
    /** The option the face text was built for. */
    private int shown = Integer.MIN_VALUE;
    /** When the face text was last compared with the option's current text. */
    private long checkedAt;
    private @Nullable Component shownText;
    private Component face = Component.empty();
    private final Motion.Fade hover = new Motion.Fade();
    private @Nullable PopoverList list;

    /**
     * A dropdown at ({@code x}, {@code y}).
     *
     * @param x
     *            the left edge, in screen coordinates
     * @param y
     *            the top edge, in screen coordinates
     * @param width
     *            the face's width; see {@link #width}
     * @param height
     *            the face's height
     * @param caption
     *            put before the current option on the face ("Deliver: "); empty for none
     * @param count
     *            how many options there are, read every frame
     * @param current
     *            the current option, read every frame; out of range shows no text
     * @param option
     *            an option's text; called when the list draws and when the current option changes
     * @param pick
     *            what picking an option does; called with an index in range, also for the current one only when the
     *            wheel or a right click lands on it (a list click on the current option just closes)
     */
    public AccentDropdown(int x, int y, int width, int height, Component caption, IntSupplier count,
            IntSupplier current, IntFunction<Component> option, IntConsumer pick) {
        super(x, y, width, height, caption);
        this.caption = caption;
        this.count = count;
        this.current = current;
        this.option = option;
        this.pick = pick;
    }

    /**
     * The width that shows {@code caption} with the widest of the options whole on the face, at the current text size.
     */
    public static int width(Font font, Component caption, int count, IntFunction<Component> option) {
        int widest = 0;
        for (int i = 0; i < count; i++) {
            widest = Math.max(widest, TextScale.width(font, option.apply(i)));
        }
        return faceWidth(TextScale.width(font, caption) + widest);
    }

    /** The face's width for text {@code textWidth} wide: the pads, the chevron and the gap before it. */
    public static int faceWidth(int textWidth) {
        return PAD + Math.max(0, textWidth) + PAD + CHEVRON + PAD;
    }

    /** How wide the face's text may be on a face {@code width} wide. */
    public static int textRoom(int width) {
        return Math.max(0, width - faceWidth(0));
    }

    /**
     * The option {@code steps} on from {@code index} among {@code count}, wrapping at both ends; {@code index} out of
     * range counts from the first. -1 when there are none.
     */
    public static int cycle(int index, int count, int steps) {
        if (count <= 0) {
            return -1;
        }
        int from = index >= 0 && index < count ? index : 0;
        return Math.floorMod(from + steps, count);
    }

    /**
     * Where {@code value} is among {@code options} (by {@code equals}; enum constants and other fixed choices), or -1;
     * for a dropdown's current option. Allocates nothing.
     */
    public static <T> int indexOf(T[] options, T value) {
        for (int i = 0; i < options.length; i++) {
            if (options[i].equals(value)) {
                return i;
            }
        }
        return -1;
    }

    /** The steps a wheel turn of {@code scrollY} notches means: down (negative) is the next option. */
    public static int wheelSteps(double scrollY) {
        return scrollY < 0 ? 1 : scrollY > 0 ? -1 : 0;
    }

    /** Greys the dropdown out and makes it inert while {@code enabled} is false. */
    public AccentDropdown enabled(BooleanSupplier enabled) {
        this.enabled = enabled;
        return this;
    }

    /** Draws the dropdown in {@code theme}'s colours instead of Lib's cyan. */
    public AccentDropdown theme(AccentTheme theme) {
        this.theme = theme;
        return this;
    }

    /** Whether its list is open. */
    public boolean isOpen() {
        return list != null && Popover.isOpen(list);
    }

    @Override
    protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
        return buttonInfo.button() == 0 || buttonInfo.button() == 1;
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 1) {
            step(-1);
            return;
        }
        onPress(event);
    }

    @Override
    public void onPress(InputWithModifiers input) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        if (isOpen()) {
            Popover.close();
            return;
        }
        open();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        int steps = wheelSteps(scrollY);
        if (steps == 0 || !active || !visible || !isMouseOver(x, y) || isOpen()) {
            return false;
        }
        step(steps);
        return true;
    }

    private void step(int steps) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        int next = cycle(current.getAsInt(), count.getAsInt(), steps);
        if (next >= 0) {
            pick.accept(next);
        }
    }

    private void open() {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        int n = count.getAsInt();
        Component[] labels = new Component[n];
        int widest = 0;
        for (int i = 0; i < n; i++) {
            labels[i] = option.apply(i);
            widest = Math.max(widest, TextScale.width(font, labels[i]));
        }
        int listWidth = Math.max(width, LIST_TEXT_X + widest + PAD + PopoverList.BAR + 1 + 2 * PopoverList.EDGE);
        PopoverList opened = PopoverList.under(new Options(labels), theme, getX(), getY(), height, listWidth,
                minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight(),
                Math.max(0, current.getAsInt()));
        list = opened;
        Popover.open(opened);
    }

    /** The list's rows: the options as they were when it opened, the current one ticked. */
    private final class Options implements PopoverList.Rows {
        private final Component[] labels;

        Options(Component[] labels) {
            this.labels = labels;
        }

        @Override
        public int count() {
            return Math.min(labels.length, count.getAsInt());
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int index, int x, int y, int width, boolean hovered,
                int mouseX, int mouseY) {
            AccentTheme look = Accent.theme(theme);
            int textY = y + (Accent.ROW - Accent.textHeight(font)) / 2;
            if (index == current.getAsInt()) {
                TICK.draw(graphics, x + 3, y + (Accent.ROW - TICK.height()) / 2, look.accent());
            }
            Accent.text(graphics, font, labels[index], x + LIST_TEXT_X, textY, width - LIST_TEXT_X - PAD,
                    hovered ? look.heading() : look.text(), mouseX, mouseY);
        }

        @Override
        public boolean pick(int index) {
            if (index != current.getAsInt()) {
                pick.accept(index);
            }
            return false;
        }
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        active = enabled.getAsBoolean();
        int now = current.getAsInt();
        long clock = Motion.now();
        // The option's text can change under the same index (language, a renamed entry); looking is cheap but builds
        // a component, so only a few times a second.
        boolean recheck = clock - checkedAt >= TEXT_RECHECK_MS;
        if (now != shown || recheck) {
            checkedAt = clock;
            Component text = now >= 0 && now < count.getAsInt() ? option.apply(now) : null;
            if (now != shown || !Objects.equals(text, shownText)) {
                shown = now;
                shownText = text;
                face = text != null ? caption.copy().append(text) : caption;
                setMessage(face);
            }
        }
        Font font = Minecraft.getInstance().font;
        Palette palette = Accent.palette();
        AccentTheme look = Accent.theme(theme);
        boolean open = isOpen();
        float lit = open ? 1.0F : hover.update(active && isHovered(), Motion.now(), Motion.level());
        int x = getX();
        int y = getY();
        if (active) {
            Accent.face(graphics, x, y, width, height, lit, theme);
        } else {
            graphics.fill(x, y, x + width, y + height, palette.slotEdge());
            graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, palette.slot());
        }
        int colour = active ? look.text() : palette.dim();
        int textY = y + (height - Accent.textHeight(font)) / 2;
        Accent.text(graphics, font, face, x + PAD, textY, textRoom(width), colour, mouseX, mouseY);
        CHEVRON_ICON.draw(graphics, x + width - PAD - CHEVRON, y + (height - CHEVRON_ICON.height()) / 2,
                active ? look.accent() : palette.dim());
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
