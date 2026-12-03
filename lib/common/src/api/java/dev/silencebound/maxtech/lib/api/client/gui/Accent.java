package dev.silencebound.maxtech.lib.api.client.gui;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix3x2f;

/**
 * The Accent Frame look shared by every MaxTech screen (Storage PRD 7.2; owner decisions 2026-10-18, "one look
 * everywhere", and 2026-12-03, flat panels and themes): flat panels with a one-pixel edge in the mod's accent (Lib's
 * teal, or a mod's {@link AccentTheme}), a title tab on top, plain square slots with a faint inset and gauge bars. The
 * player picks a {@link GuiTheme} (dark, light, high contrast); {@link #palette()} gives its colours and
 * {@link #theme(AccentTheme)} fits a mod's accent theme to it, so screens read colours from these every frame instead
 * of keeping their own. Drawn with plain fills as pixel art, so it needs no textures and scales cleanly. The widgets
 * built on it are {@link AccentButton}, {@link IconButton}, {@link ScrollBar}, {@link AccentToast},
 * {@link AccentPanel}, {@link AccentInset}, {@link AccentRow}, {@link AccentReadout}, {@link AccentTag},
 * {@link AccentTabRow} and {@link AccentStatus}; they animate as {@link Motion} says. Positions are absolute screen
 * coordinates. Client only.
 */
@ApiStatus.Experimental
public final class Accent {
    /**
     * The dark rim around dots. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().outline()} every frame instead
     */
    @Deprecated
    public static final int OUTLINE = 0xFF0C0E10;
    /**
     * The panel fill. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().panel()} every frame instead
     */
    @Deprecated
    public static final int GRAPHITE = 0xFF22272B;
    /**
     * The bevel panels had before they were flat; nothing draws it now. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().slotEdge()} every frame instead
     */
    @Deprecated
    public static final int BEVEL = 0xFF2C3135;
    /**
     * The fill of slots, wells and idle button faces. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().slot()} every frame instead
     */
    @Deprecated
    public static final int SLOT = 0xFF171A1D;
    /**
     * The edge of slots, bars and idle button faces. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().slotEdge()} every frame instead
     */
    @Deprecated
    public static final int SLOT_EDGE = 0xFF3A4248;
    /**
     * The panel edge and the edge of hovered and lit faces. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.theme().accent()} every frame instead
     */
    @Deprecated
    public static final int ACCENT = 0xFF3FC3E0;
    /**
     * The fill of hovered and lit faces. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.theme().accentDim()} every frame instead
     */
    @Deprecated
    public static final int ACCENT_DIM = 0xFF1C5660;
    /**
     * Body text and button labels. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.theme().text()} every frame instead
     */
    @Deprecated
    public static final int TEXT = 0xFF9FD3D9;
    /**
     * Secondary text: labels, subtitles, disabled button labels. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().label()} every frame instead
     */
    @Deprecated
    public static final int LABEL = 0xFF8A9AA3;
    /**
     * The bright end of the gauge gradient. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.theme().barTop()} every frame instead
     */
    @Deprecated
    public static final int BAR_TOP = 0xFF46B2BD;
    /**
     * The dark end of the gauge gradient. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.theme().barBottom()} every frame instead
     */
    @Deprecated
    public static final int BAR_BOTTOM = 0xFF294C86;
    /**
     * Warnings: an amber badge or toast. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().amber()} every frame instead
     */
    @Deprecated
    public static final int AMBER = 0xFFE0A030;
    /**
     * Errors: a red badge or toast. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().red()} every frame instead
     */
    @Deprecated
    public static final int RED = 0xFFD8504A;
    /**
     * Running, done, fine: a status dot, a tag or a log edge. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().green()} every frame instead
     */
    @Deprecated
    public static final int GREEN = 0xFF55C46A;
    /**
     * Values the player can change in place (a card's choice words). The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().gold()} every frame instead
     */
    @Deprecated
    public static final int GOLD = 0xFFE3C15A;
    /**
     * Headings, links and live values. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.theme().heading()} every frame instead
     */
    @Deprecated
    public static final int CYAN = BAR_TOP;
    /**
     * Text and marks that are switched off or dimmed. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().dim()} every frame instead
     */
    @Deprecated
    public static final int DIM = 0xFF4A5257;
    /**
     * Text under the mouse (a link, a clickable word). The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().bright()} every frame instead
     */
    @Deprecated
    public static final int BRIGHT = 0xFFE4F6F8;
    /**
     * A faint fill over a hovered list row. The dark theme's value.
     *
     * @deprecated themes change this colour; read {@code Accent.palette().hoverFill()} every frame instead
     */
    @Deprecated
    public static final int HOVER_FILL = 0x14FFFFFF;
    /** How far a panel's title tab sticks out above the panel. */
    public static final int TAB_HEIGHT = 12;
    /**
     * The height of a list row with one line of text: 8 px of text, 2 px above and 2 px below, so rows of 9 px text
     * never touch (audit X5, 2026-12-03). Lists use it instead of their own 10 or 11 px.
     */
    public static final int ROW = 12;
    /** The height of a list row with two lines of text (a name and a source, say): two lines 10 px apart and 2 px. */
    public static final int ROW_TWO = 22;
    /** The smallest a button label is drawn to fit before it is cut instead. */
    private static final float MIN_LABEL_SCALE = 0.6F;

    private static volatile Supplier<String> themeSource = GuiTheme.DARK::configName;
    /**
     * Fitted accent themes per GUI theme, by identity; filled on first use, so drawing allocates nothing after. Mods
     * keep their themes in constants, so a few entries cover them; a cache that grows past {@link #FITTED_MAX} (themes
     * made per frame) starts over instead of growing.
     */
    private static final Map<GuiTheme, IdentityHashMap<AccentTheme, AccentTheme>> FITTED = new EnumMap<>(
            GuiTheme.class);
    /** The most fitted themes kept per GUI theme. */
    static final int FITTED_MAX = 16;

    private Accent() {
    }

    /** How many fitted themes the cache holds for {@code look}; for tests. */
    static int fittedCount(GuiTheme look) {
        IdentityHashMap<AccentTheme, AccentTheme> cache = FITTED.get(look);
        return cache == null ? 0 : cache.size();
    }

    /**
     * Sets where the GUI theme is read from; Lib calls it once at client init with its client config. Until then the
     * theme is {@link GuiTheme#DARK}.
     *
     * @param source
     *            read on every draw on the client thread; must not throw
     */
    @ApiStatus.Internal
    public static void setThemeSource(Supplier<String> source) {
        themeSource = source;
    }

    /** The player's GUI theme now. */
    public static GuiTheme guiTheme() {
        return GuiTheme.fromConfig(themeSource.get());
    }

    /** The current theme's frame and status colours; read it every frame, it changes when the player switches. */
    public static Palette palette() {
        return guiTheme().palette();
    }

    /** Lib's own accent theme (teal) fitted to the current GUI theme: accent, gauge, body text and heading colours. */
    public static AccentTheme theme() {
        return theme(AccentTheme.LIB);
    }

    /**
     * {@code theme} fitted to the current GUI theme ({@link Palette#fit}); the same instance in the dark theme. Cached
     * per instance (a few per GUI theme), so keep a mod's theme in a constant: a theme made anew every frame works but
     * is fitted again each time. Client thread.
     */
    public static AccentTheme theme(AccentTheme theme) {
        GuiTheme look = guiTheme();
        if (look == GuiTheme.DARK) {
            return theme;
        }
        IdentityHashMap<AccentTheme, AccentTheme> cache = FITTED.get(look);
        if (cache == null) {
            cache = new IdentityHashMap<>();
            FITTED.put(look, cache);
        }
        AccentTheme fitted = cache.get(theme);
        if (fitted == null) {
            if (cache.size() >= FITTED_MAX) {
                cache.clear();
            }
            fitted = Palette.fit(theme, look);
            cache.put(theme, fitted);
        }
        return fitted;
    }

    /**
     * The panel with its title tab sticking out above it; the tab is as wide as the title, and a title wider than the
     * panel ends with an ellipsis.
     */
    public static void panel(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component title) {
        panel(graphics, font, x, y, width, height, title, Integer.MIN_VALUE, Integer.MIN_VALUE);
    }

    /** {@link #panel}; while the mouse is on a shortened title, the whole title shows as a tooltip. */
    public static void panel(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component title, int mouseX, int mouseY) {
        panel(graphics, font, x, y, width, height, title, mouseX, mouseY, AccentTheme.LIB);
    }

    /**
     * {@link #panel(GuiGraphicsExtractor, Font, int, int, int, int, Component, int, int)} in {@code theme}'s colours.
     */
    public static void panel(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component title, int mouseX, int mouseY, AccentTheme theme) {
        AccentTheme look = theme(theme);
        int room = Math.max(0, width - 24);
        int tabWidth = Math.min(font.width(title), room) + 12;
        int tabY = y - TAB_HEIGHT + 1;
        box(graphics, x + 6, tabY, tabWidth, TAB_HEIGHT + 1, look);
        box(graphics, x, y, width, height, look);
        // The tab opens into the panel: no edge between them.
        graphics.fill(x + 7, y, x + 5 + tabWidth, y + 1, palette().panel());
        if (font.width(title) <= room) {
            TextScale.text(graphics, font, title, x + 12, tabY + 3, look.text(), false);
        } else {
            text(graphics, font, title, x + 12, tabY + 3, room, look.text(), mouseX, mouseY);
        }
    }

    /**
     * Where a panel {@code size} tall starts on a screen {@code available} tall: centred, keeping the title tab on the
     * screen while there is room for it and never pushing the panel's bottom off a screen it fits on.
     */
    public static int top(int available, int size) {
        return LayoutCheck.place(available, size, TAB_HEIGHT);
    }

    /** A flat panel box with a one-pixel edge in Lib's accent. */
    public static void box(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        box(graphics, x, y, width, height, theme());
    }

    /** A flat panel box with a one-pixel edge in {@code theme}'s accent. */
    public static void box(GuiGraphicsExtractor graphics, int x, int y, int width, int height, AccentTheme theme) {
        graphics.fill(x, y, x + width, y + height, theme(theme).accent());
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, palette().panel());
    }

    /** A plain square slot frame around the 16x16 item at ({@code itemX}, {@code itemY}). */
    public static void slot(GuiGraphicsExtractor graphics, int itemX, int itemY) {
        well(graphics, itemX - 1, itemY - 1, 18, 18);
    }

    /**
     * A sunken well covering the rectangle: the slot edge, the slot fill and a faint inset line along the top and left
     * inside the edge. Slots, wells, bars and idle faces share it.
     */
    public static void well(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        Palette p = palette();
        graphics.fill(x, y, x + width, y + height, p.slotEdge());
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, p.slot());
        if (p.slotShade() != p.slot() && width > 3 && height > 3) {
            graphics.fill(x + 1, y + 1, x + width - 1, y + 2, p.slotShade());
            graphics.fill(x + 1, y + 2, x + 2, y + height - 1, p.slotShade());
        }
    }

    /** A vertical gauge filled from the bottom, blue below to cyan on top; {@code fraction} from 0 to 1. */
    public static void verticalBar(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float fraction) {
        verticalBar(graphics, x, y, width, height, fraction, AccentTheme.LIB);
    }

    /** {@link #verticalBar(GuiGraphicsExtractor, int, int, int, int, float)} in {@code theme}'s gauge colours. */
    public static void verticalBar(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float fraction,
            AccentTheme theme) {
        AccentTheme look = theme(theme);
        well(graphics, x - 1, y - 1, width + 2, height + 2);
        int filled = Math.round(height * Math.clamp(fraction, 0.0F, 1.0F));
        if (filled > 0) {
            graphics.fillGradient(x, y + height - filled, x + width, y + height, look.barTop(), look.barBottom());
        }
    }

    /** A horizontal progress track filled from the left, blue to cyan; {@code fraction} from 0 to 1. */
    public static void horizontalBar(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
            float fraction) {
        horizontalBar(graphics, x, y, width, height, fraction, AccentTheme.LIB);
    }

    /** {@link #horizontalBar(GuiGraphicsExtractor, int, int, int, int, float)} in {@code theme}'s gauge colours. */
    public static void horizontalBar(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float fraction,
            AccentTheme theme) {
        AccentTheme look = theme(theme);
        well(graphics, x - 1, y - 1, width + 2, height + 2);
        int filled = Math.round(width * Math.clamp(fraction, 0.0F, 1.0F));
        for (int i = 0; i < filled; i++) {
            graphics.fill(x + i, y, x + i + 1, y + height, blend(look.barBottom(), look.barTop(), (float) i / width));
        }
    }

    /**
     * A flat button face; accent edged when hovered. A label a little wider than the button is drawn smaller to fit
     * (step buttons such as "-100"); one much wider ends with an ellipsis.
     */
    public static void button(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label, boolean hovered) {
        button(graphics, font, x, y, width, height, label, hovered, AccentTheme.LIB);
    }

    /**
     * {@link #button(GuiGraphicsExtractor, Font, int, int, int, int, Component, boolean)} in {@code theme}'s colours.
     */
    public static void button(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label, boolean hovered, AccentTheme theme) {
        button(graphics, font, x, y, width, height, label, hovered ? 1.0F : 0.0F, false, theme);
    }

    /**
     * An animated button face: {@code hover} from 0 to 1 blends the idle face into the hovered one (a
     * {@link Motion.Fade} value), and a {@code pressed} button shows its label one pixel lower.
     */
    public static void button(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label, float hover, boolean pressed, AccentTheme theme) {
        face(graphics, x, y, width, height, hover, theme);
        label(graphics, font, x, pressed ? y + 1 : y, width, height, label, theme(theme).text());
    }

    /**
     * {@link #button(GuiGraphicsExtractor, Font, int, int, int, int, Component, boolean)}; while the mouse is on a
     * button whose label was shortened, the whole label shows as a tooltip.
     */
    public static void button(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label, boolean hovered, int mouseX, int mouseY) {
        button(graphics, font, x, y, width, height, label, hovered, mouseX, mouseY, AccentTheme.LIB);
    }

    /** The tooltip variant of {@code button} in {@code theme}'s colours. */
    public static void button(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label, boolean hovered, int mouseX, int mouseY, AccentTheme theme) {
        button(graphics, font, x, y, width, height, label, hovered, theme);
        cutLabelTooltip(graphics, font, x, y, width, height, label, mouseX, mouseY);
    }

    /** Shows a button's whole label as a tooltip while the mouse is on it and the label had to be shortened. */
    public static void cutLabelTooltip(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label, int mouseX, int mouseY) {
        if (font.width(label) > labelRoom(width) && mouseOver(graphics, x, y, width, height, mouseX, mouseY)) {
            graphics.setComponentTooltipForNextFrame(font, List.of(label), mouseX, mouseY);
        }
    }

    /** A lit button face (the current mode tab, a toggle that is on); the label is fitted like {@link #button}'s. */
    public static void litButton(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label) {
        litButton(graphics, font, x, y, width, height, label, AccentTheme.LIB);
    }

    /** {@link #litButton(GuiGraphicsExtractor, Font, int, int, int, int, Component)} in {@code theme}'s colours. */
    public static void litButton(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label, AccentTheme theme) {
        litFace(graphics, x, y, width, height, theme);
        label(graphics, font, x, y, width, height, label, theme(theme).text());
    }

    /** A greyed button face for a button that cannot act now; the label is fitted like {@link #button}'s. */
    public static void disabledButton(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label) {
        Palette p = palette();
        graphics.fill(x, y, x + width, y + height, p.slotEdge());
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, p.slot());
        label(graphics, font, x, y, width, height, label, p.label());
    }

    /**
     * The scale a label {@code labelWidth} wide is drawn at in {@code room}: 1 when it fits, smaller when a smaller
     * label fits and stays readable, 0 when it must be cut with an ellipsis instead.
     */
    public static float labelScale(int labelWidth, int room) {
        if (labelWidth <= room) {
            return 1.0F;
        }
        float scale = (float) room / labelWidth;
        return scale >= MIN_LABEL_SCALE ? scale : 0.0F;
    }

    /** The width a button's label may take: two pixels clear of each edge. */
    public static int labelRoom(int width) {
        return Math.max(0, width - 4);
    }

    private static void label(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
            Component label, int colour) {
        int room = labelRoom(width);
        int ty = y + (height - 8) / 2;
        int labelWidth = font.width(label);
        float scale = labelScale(labelWidth, room);
        if (scale == 1.0F) {
            TextScale.text(graphics, font, label, x + (width - labelWidth) / 2, ty, colour, false);
            return;
        }
        if (scale > 0) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(x + (width - labelWidth * scale) / 2, ty + 4 * (1 - scale));
            graphics.pose().scale(scale, scale);
            TextScale.text(graphics, font, label, 0, 0, colour, false);
            graphics.pose().popMatrix();
            return;
        }
        String fitted = TextFit.fit(label.getString(), room, font::width);
        TextScale.text(graphics, font, fitted, x + (width - font.width(fitted)) / 2, ty, colour, false);
    }

    /**
     * Draws {@code text} cut to {@code width} with an ellipsis, showing the whole text as a tooltip while the mouse is
     * on it ({@link TextFit}). Positions are in the current pose's space (a container screen's labels are relative to
     * the panel), the mouse in screen coordinates. Nothing is drawn for a width of 0 or less.
     */
    public static void text(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int width,
            int colour, int mouseX, int mouseY) {
        if (width <= 0) {
            return;
        }
        if (TextScale.width(font, text) <= width) {
            TextScale.text(graphics, font, text, x, y, colour, false);
            return;
        }
        String plain = text.getString();
        TextScale.text(graphics, font, TextFit.fit(plain, width, s -> TextScale.width(font, s)), x, y, colour, false);
        if (mouseOver(graphics, x, y - 1, width, TextScale.lineHeight(font) + 1, mouseX, mouseY)) {
            graphics.setComponentTooltipForNextFrame(font, List.of(text), mouseX, mouseY);
        }
    }

    /**
     * Whether the mouse, in screen coordinates, is on the rectangle given in the current pose's space. Only the pose's
     * translation and scale are applied; MaxTech screens use no other.
     */
    private static boolean mouseOver(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int mouseX,
            int mouseY) {
        Matrix3x2f pose = graphics.pose();
        float left = pose.m00() * x + pose.m20();
        float top = pose.m11() * y + pose.m21();
        return mouseX >= left && mouseX < left + pose.m00() * width && mouseY >= top
                && mouseY < top + pose.m11() * height;
    }

    /** A button face for a pressed-in state (a toggle that is on, an open tab): accent edge, dim accent inside. */
    public static void litFace(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        litFace(graphics, x, y, width, height, AccentTheme.LIB);
    }

    /** {@link #litFace(GuiGraphicsExtractor, int, int, int, int)} in {@code theme}'s accent colours. */
    public static void litFace(GuiGraphicsExtractor graphics, int x, int y, int width, int height, AccentTheme theme) {
        AccentTheme look = theme(theme);
        graphics.fill(x, y, x + width, y + height, look.accent());
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, look.accentDim());
    }

    /** A button face with no label, for icon buttons: accent edged when hovered. */
    public static void face(GuiGraphicsExtractor graphics, int x, int y, int width, int height, boolean hovered) {
        face(graphics, x, y, width, height, hovered, AccentTheme.LIB);
    }

    /** {@link #face(GuiGraphicsExtractor, int, int, int, int, boolean)} in {@code theme}'s accent colours. */
    public static void face(GuiGraphicsExtractor graphics, int x, int y, int width, int height, boolean hovered,
            AccentTheme theme) {
        face(graphics, x, y, width, height, hovered ? 1.0F : 0.0F, theme);
    }

    /** A face part way between idle (0) and hovered (1), for a hover that fades ({@link Motion.Fade}). */
    public static void face(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float hover,
            AccentTheme theme) {
        graphics.fill(x, y, x + width, y + height, faceEdge(hover, theme));
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, faceFill(hover, theme));
    }

    /** The edge colour of a button face: the theme's accent when hovered, the slot edge otherwise. */
    public static int faceEdge(boolean hovered, AccentTheme theme) {
        return faceEdge(hovered ? 1.0F : 0.0F, theme);
    }

    /** The edge colour of a face {@code hover} of the way (0 to 1) from idle to hovered. */
    public static int faceEdge(float hover, AccentTheme theme) {
        return mixFade(palette().slotEdge(), theme(theme).accent(), hover);
    }

    /** The fill colour of a button face: the theme's dim accent when hovered, the slot colour otherwise. */
    public static int faceFill(boolean hovered, AccentTheme theme) {
        return faceFill(hovered ? 1.0F : 0.0F, theme);
    }

    /** The fill colour of a face {@code hover} of the way (0 to 1) from idle to hovered. */
    public static int faceFill(float hover, AccentTheme theme) {
        return mixFade(palette().slot(), theme(theme).accentDim(), hover);
    }

    private static int mixFade(int idle, int lit, float t) {
        if (t <= 0.0F) {
            return idle;
        }
        return t >= 1.0F ? lit : blend(idle, lit, t);
    }

    /** A square dot {@code size} wide in {@code colour} with a rim, for badges and changed-setting marks. */
    public static void dot(GuiGraphicsExtractor graphics, int x, int y, int size, int colour) {
        graphics.fill(x - 1, y - 1, x + size + 1, y + size + 1, palette().outline());
        graphics.fill(x, y, x + size, y + size, colour);
    }

    /** How tall a line of text draws: the line height without the gap below it. */
    public static int textHeight(Font font) {
        return TextScale.lineHeight(font) - 1;
    }

    /** {@code argb} with its alpha replaced by {@code alpha} (0 to 255). */
    public static int withAlpha(int argb, int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (argb & 0x00FFFFFF);
    }

    /** Whether the point is inside the rectangle. */
    public static boolean contains(int x, int y, int width, int height, double px, double py) {
        return px >= x && py >= y && px < x + width && py < y + height;
    }

    /** {@code from} blended toward {@code to} by {@code t} (0 to 1), opaque. */
    static int blend(int from, int to, float t) {
        int r = channel(from, to, t, 16);
        int g = channel(from, to, t, 8);
        int b = channel(from, to, t, 0);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int channel(int from, int to, float t, int shift) {
        int a = from >> shift & 0xFF;
        int b = to >> shift & 0xFF;
        return Math.round(a + (b - a) * t);
    }
}
