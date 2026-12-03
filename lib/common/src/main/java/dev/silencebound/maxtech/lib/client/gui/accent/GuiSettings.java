package dev.silencebound.maxtech.lib.client.gui.accent;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.GuiMotion;
import dev.silencebound.maxtech.lib.api.client.gui.GuiTheme;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.Motion;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.config.ClientConfig;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The small settings button on every MaxTech screen and the popover it opens, where the player picks the GUI theme and
 * motion level (owner decision 2026-12-03); both write Lib's client config, and the screen changes at once. Lib's
 * client glue places the button when a screen lays itself out ({@link #place}: above the panel's top right corner,
 * beside the panel, or in a window corner, wherever it covers no widget, the panel or its title tab), draws it after
 * the screen and routes clicks and Escape to it first. One per client. Client thread only; the layout math is plain
 * arithmetic.
 */
public final class GuiSettings {
    /** The button's edge length. */
    public static final int BUTTON = 11;
    /** Room between the button and the window's edges, the panel or the popover. */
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
    /** What layout checks call the button. */
    public static final String NAME = "GUI settings button";

    /** Three sliders with knobs of one size, as the settings icon. */
    private static final Icon ICON = Icon.glyph(".#.......", "#########", ".#.......", "......#..", "#########",
            "......#..", "....#....", "#########", "....#....");
    private static final GuiTheme[] THEMES = GuiTheme.values();
    private static final GuiMotion[] MOTIONS = GuiMotion.values();
    private static final Motion.Fade HOVER = new Motion.Fade();

    /** Where the button is on the current screen, or null when the screen has no free spot or is not a MaxTech one. */
    private static LayoutCheck.@Nullable Box button;
    private static int screenWidth;
    private static int screenHeight;
    private static boolean open;

    private GuiSettings() {
    }

    /**
     * Where the button goes on a screen {@code width} by {@code height}: the first spot of above the panel's top right
     * corner (in the title tab's strip), right of the panel's top, left of it, the window's top right and top left
     * corner that lies on the screen and overlaps none of {@code widgets}, the {@code panel} and its {@code tab}; null
     * when none does. Pure.
     */
    public static LayoutCheck.@Nullable Box place(int width, int height, LayoutCheck.@Nullable Box panel,
            LayoutCheck.@Nullable Box tab, List<LayoutCheck.Box> widgets) {
        int[] spots = panel == null
                ? new int[]{width - MARGIN - BUTTON, MARGIN, MARGIN, MARGIN}
                : new int[]{panel.right() - BUTTON, panel.y() - BUTTON, panel.right() + MARGIN, panel.y(),
                        panel.x() - MARGIN - BUTTON, panel.y(), width - MARGIN - BUTTON, MARGIN, MARGIN, MARGIN};
        for (int i = 0; i < spots.length; i += 2) {
            LayoutCheck.Box box = new LayoutCheck.Box(NAME, spots[i], spots[i + 1], BUTTON, BUTTON);
            if (free(box, width, height, panel, tab, widgets)) {
                return box;
            }
        }
        return null;
    }

    private static boolean free(LayoutCheck.Box box, int width, int height, LayoutCheck.@Nullable Box panel,
            LayoutCheck.@Nullable Box tab, List<LayoutCheck.Box> widgets) {
        if (!box.inside(width, height) || (panel != null && box.overlaps(panel))
                || (tab != null && box.overlaps(tab))) {
            return false;
        }
        for (LayoutCheck.Box widget : widgets) {
            if (box.overlaps(widget)) {
                return false;
            }
        }
        return true;
    }

    /** Puts the button at {@code box} (null: none) on a screen {@code width} by {@code height}, closed. */
    public static void attach(LayoutCheck.@Nullable Box box, int width, int height) {
        button = box;
        screenWidth = width;
        screenHeight = height;
        open = false;
    }

    /**
     * Whether the button, where it is now, shares a pixel with the rectangle: a widget the screen added or moved after
     * it laid itself out, so the button must be placed again. False without a button. Allocates nothing; checked every
     * frame.
     */
    public static boolean covers(int x, int y, int width, int height) {
        LayoutCheck.Box at = button;
        return at != null && width > 0 && height > 0 && x < at.right() && at.x() < x + width && y < at.bottom()
                && at.y() < y + height;
    }

    /** Where the button is now, or null. */
    public static LayoutCheck.@Nullable Box button() {
        return button;
    }

    /** The popover's height: a heading and a row per choice, for themes and for motion. */
    public static int height() {
        return 2 * PAD + 2 * HEADING + (THEMES.length + MOTIONS.length) * ROW + PAD;
    }

    /** The popover's left edge for a button at {@code box}: right-aligned with it, kept on the screen. */
    public static int popoverX(LayoutCheck.Box box, int width) {
        return Math.clamp(box.right() - WIDTH, 0, Math.max(0, width - WIDTH));
    }

    /** The popover's top edge: below the button, or above it when there is no room below. */
    public static int popoverY(LayoutCheck.Box box, int height) {
        int below = box.bottom() + 1;
        return below + height() <= height ? below : Math.max(0, box.y() - 1 - height());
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
     * Which choice of a popover at ({@code left}, {@code top}) is at the point: 0 to 2 for a theme, 3 to 5 for a motion
     * level, -1 for none. Pure.
     */
    public static int choiceAt(int left, int top, double px, double py) {
        int x = left + PAD;
        if (px < x || px >= x + WIDTH - 2 * PAD) {
            return -1;
        }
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

    /** Closes the popover (Escape). */
    public static void close() {
        open = false;
    }

    /**
     * Handles a left click; returns true when the click was the button's or the open popover's, so the screen must not
     * see it. A click outside an open popover closes it and is eaten too, so closing never presses something behind.
     */
    public static boolean click(double px, double py) {
        LayoutCheck.Box box = button;
        if (box == null) {
            return false;
        }
        if (Accent.contains(box.x(), box.y(), BUTTON, BUTTON, px, py)) {
            open = !open;
            return true;
        }
        if (!open) {
            return false;
        }
        int left = popoverX(box, screenWidth);
        int top = popoverY(box, screenHeight);
        int choice = choiceAt(left, top, px, py);
        if (choice >= 0 && choice < THEMES.length) {
            ClientConfig.setGuiTheme(THEMES[choice].configName());
        } else if (choice >= THEMES.length) {
            ClientConfig.setGuiMotion(MOTIONS[choice - THEMES.length].configName());
        } else if (!Accent.contains(left, top, WIDTH, height(), px, py)) {
            open = false;
        }
        return true;
    }

    /** Draws the button and, when open, the popover; returns whether the mouse is on the button (for its tooltip). */
    public static boolean draw(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        LayoutCheck.Box box = button;
        if (box == null) {
            return false;
        }
        int bx = box.x();
        int by = box.y();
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
            drawPopover(graphics, font, box, mouseX, mouseY);
        }
        return over && !open;
    }

    private static void drawPopover(GuiGraphicsExtractor graphics, Font font, LayoutCheck.Box box, int mouseX,
            int mouseY) {
        int x = popoverX(box, screenWidth);
        int top = popoverY(box, screenHeight);
        Accent.box(graphics, x, top, WIDTH, height());
        int hovered = choiceAt(x, top, mouseX, mouseY);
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
