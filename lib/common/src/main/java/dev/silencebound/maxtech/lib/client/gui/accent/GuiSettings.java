package dev.silencebound.maxtech.lib.client.gui.accent;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.GuiMotion;
import dev.silencebound.maxtech.lib.api.client.gui.GuiTheme;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.Motion;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.config.ClientConfig;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/**
 * The small settings button in the top right corner of every MaxTech screen and the popover it opens, where the player
 * picks the GUI theme and motion level (owner decision 2026-12-03); both write Lib's client config, and the screen
 * changes at once. Lib's client glue draws it after the screen and routes clicks and Escape to it first. One per
 * client: the popover closes whenever a screen opens. Client thread only; the layout math is plain arithmetic.
 */
public final class GuiSettings {
    /** The corner button's edge length. */
    public static final int BUTTON = 11;
    /** Room between the button and the window's edges. */
    public static final int MARGIN = 2;
    /** The popover's width. */
    public static final int WIDTH = 96;
    /** One choice row's height. */
    public static final int ROW = 12;
    /** Room inside the popover's edge. */
    public static final int PAD = 4;
    /** A heading line's height. */
    public static final int HEADING = 11;
    /** Lang key of the button's tooltip and the popover's title. */
    public static final String TITLE_KEY = "maxtech_lib.gui.settings.title";
    /** Lang key of the theme heading. */
    public static final String THEME_KEY = "maxtech_lib.gui.settings.theme";
    /** Lang key of the motion heading. */
    public static final String MOTION_KEY = "maxtech_lib.gui.settings.motion";
    /** Lang key prefix of a theme's name, followed by its config name. */
    public static final String THEME_PREFIX = "maxtech_lib.gui.settings.theme.";
    /** Lang key prefix of a motion level's name, followed by its config name. */
    public static final String MOTION_PREFIX = "maxtech_lib.gui.settings.motion.";

    /** Three sliders with knobs of one size, as the settings icon. */
    private static final Icon ICON = Icon.glyph(".#.......", "#########", ".#.......", "......#..", "#########",
            "......#..", "....#....", "#########", "....#....");
    private static final GuiTheme[] THEMES = GuiTheme.values();
    private static final GuiMotion[] MOTIONS = GuiMotion.values();

    private static boolean open;
    private static final Motion.Fade HOVER = new Motion.Fade();

    private GuiSettings() {
    }

    /** The button's left edge on a window {@code screenWidth} wide. */
    public static int buttonX(int screenWidth) {
        return screenWidth - MARGIN - BUTTON;
    }

    /** The button's top edge. */
    public static int buttonY() {
        return MARGIN;
    }

    /** The popover's height: a heading and a row per choice, for themes and for motion. */
    public static int height() {
        return 2 * PAD + 2 * HEADING + (THEMES.length + MOTIONS.length) * ROW + PAD;
    }

    /** The popover's left edge: right-aligned under the button. */
    public static int popoverX(int screenWidth) {
        return screenWidth - MARGIN - WIDTH;
    }

    /** The popover's top edge: just below the button. */
    public static int popoverY() {
        return MARGIN + BUTTON + 1;
    }

    /** The top of the first theme row in a popover at {@code top}. */
    static int themeRowsY(int top) {
        return top + PAD + HEADING;
    }

    /** The top of the first motion row in a popover at {@code top}. */
    static int motionRowsY(int top) {
        return themeRowsY(top) + THEMES.length * ROW + PAD + HEADING;
    }

    /**
     * Which choice is at the point: 0 to 2 for a theme, 3 to 5 for a motion level, -1 for none. Pure, for clicks and
     * tests.
     */
    public static int choiceAt(int screenWidth, double px, double py) {
        int x = popoverX(screenWidth) + PAD;
        int rowWidth = WIDTH - 2 * PAD;
        if (px < x || px >= x + rowWidth) {
            return -1;
        }
        int top = popoverY();
        int themes = themeRowsY(top);
        if (py >= themes && py < themes + THEMES.length * ROW) {
            return (int) ((py - themes) / ROW);
        }
        int motions = motionRowsY(top);
        if (py >= motions && py < motions + MOTIONS.length * ROW) {
            return THEMES.length + (int) ((py - motions) / ROW);
        }
        return -1;
    }

    /** Whether the popover is open. */
    public static boolean isOpen() {
        return open;
    }

    /** Closes the popover (a screen opened, Escape). */
    public static void close() {
        open = false;
    }

    /**
     * Handles a left click on a screen {@code screenWidth} wide; returns true when the click was the button's or the
     * open popover's, so the screen must not see it. A click outside an open popover closes it and is eaten too, so
     * closing never presses something behind.
     */
    public static boolean click(int screenWidth, double px, double py) {
        if (Accent.contains(buttonX(screenWidth), buttonY(), BUTTON, BUTTON, px, py)) {
            open = !open;
            return true;
        }
        if (!open) {
            return false;
        }
        int choice = choiceAt(screenWidth, px, py);
        if (choice >= 0 && choice < THEMES.length) {
            ClientConfig.setGuiTheme(THEMES[choice].configName());
        } else if (choice >= THEMES.length) {
            ClientConfig.setGuiMotion(MOTIONS[choice - THEMES.length].configName());
        } else if (!Accent.contains(popoverX(screenWidth), popoverY(), WIDTH, height(), px, py)) {
            open = false;
        }
        return true;
    }

    /** Draws the button and, when open, the popover; returns whether the mouse is on the button (for its tooltip). */
    public static boolean draw(GuiGraphicsExtractor graphics, Font font, int screenWidth, int mouseX, int mouseY) {
        int bx = buttonX(screenWidth);
        int by = buttonY();
        boolean over = Accent.contains(bx, by, BUTTON, BUTTON, mouseX, mouseY);
        float hover = HOVER.update(over, Motion.now(), Motion.level());
        AccentTheme theme = Accent.theme();
        if (open) {
            Accent.litFace(graphics, bx, by, BUTTON, BUTTON, AccentTheme.LIB);
        } else {
            Accent.face(graphics, bx, by, BUTTON, BUTTON, hover, AccentTheme.LIB);
        }
        ICON.drawCentred(graphics, bx, by, BUTTON, BUTTON, over || open ? theme.heading() : theme.text());
        if (open) {
            drawPopover(graphics, font, screenWidth, mouseX, mouseY);
        }
        return over && !open;
    }

    private static void drawPopover(GuiGraphicsExtractor graphics, Font font, int screenWidth, int mouseX, int mouseY) {
        int x = popoverX(screenWidth);
        int top = popoverY();
        Accent.box(graphics, x, top, WIDTH, height());
        int hovered = choiceAt(screenWidth, mouseX, mouseY);
        int label = Accent.palette().label();
        TextScale.text(graphics, font, Component.translatable(THEME_KEY), x + PAD, top + PAD + 1, label, false);
        GuiTheme theme = Accent.guiTheme();
        int y = themeRowsY(top);
        for (int i = 0; i < THEMES.length; i++) {
            row(graphics, font, x + PAD, y + i * ROW, Component.translatable(THEME_PREFIX + THEMES[i].configName()),
                    THEMES[i] == theme, hovered == i);
        }
        int motionTop = motionRowsY(top);
        TextScale.text(graphics, font, Component.translatable(MOTION_KEY), x + PAD, motionTop - HEADING + 1, label,
                false);
        GuiMotion motion = Motion.level();
        for (int i = 0; i < MOTIONS.length; i++) {
            row(graphics, font, x + PAD, motionTop + i * ROW,
                    Component.translatable(MOTION_PREFIX + MOTIONS[i].configName()), MOTIONS[i] == motion,
                    hovered == THEMES.length + i);
        }
    }

    private static void row(GuiGraphicsExtractor graphics, Font font, int x, int y, Component text, boolean on,
            boolean over) {
        int width = WIDTH - 2 * PAD;
        if (on) {
            Accent.litButton(graphics, font, x, y, width, ROW - 1, text);
        } else {
            Accent.button(graphics, font, x, y, width, ROW - 1, text, over);
        }
    }
}
