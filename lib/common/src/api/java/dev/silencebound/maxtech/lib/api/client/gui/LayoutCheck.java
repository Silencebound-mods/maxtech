package dev.silencebound.maxtech.lib.api.client.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A cheap check that a screen's laid-out pieces stay on the screen, that its widgets and the text it draws do not
 * overlap and keep {@link #MIN_GAP} apart, plus the placement math screens share. Minecraft never makes the GUI smaller
 * than 320 x 240 scaled pixels (it picks a lower GUI scale instead), so a layout that passes at that size passes
 * everywhere. The check is plain arithmetic for JUnit; Lib also runs it on every MaxTech screen in dev runs, with the
 * runs of text {@link TextScale} drew in one frame ({@link #recordTexts}), and logs what it finds. Client only for
 * {@link #widgets}; the rest is pure.
 */
@ApiStatus.Experimental
public final class LayoutCheck {
    /** The smallest GUI Minecraft lays out: it lowers the GUI scale rather than go below this. */
    public static final int MIN_GUI_WIDTH = 320;
    /** See {@link #MIN_GUI_WIDTH}. */
    public static final int MIN_GUI_HEIGHT = 240;
    /**
     * The least room between two widgets, two runs of text, or a run of text and a widget it is not part of (audit X9,
     * 2026-12-03). Widgets that touch are reported too.
     */
    public static final int MIN_GAP = 2;

    /** The text runs drawn since {@link #recordTexts}; null while nothing records. */
    private static @Nullable List<Box> recorded;

    private LayoutCheck() {
    }

    /**
     * A named rectangle in screen coordinates.
     *
     * @param name
     *            what the problems call it
     * @param x
     *            the left edge
     * @param y
     *            the top edge
     * @param width
     *            the width
     * @param height
     *            the height
     */
    public record Box(String name, int x, int y, int width, int height) {
        /** The right edge, exclusive. */
        public int right() {
            return x + width;
        }

        /** The bottom edge, exclusive. */
        public int bottom() {
            return y + height;
        }

        /** Whether it covers no pixel; empty boxes are never reported. */
        public boolean empty() {
            return width <= 0 || height <= 0;
        }

        /** Whether the two share at least one pixel; boxes that only touch do not overlap. */
        public boolean overlaps(Box other) {
            return !empty() && !other.empty() && x < other.right() && other.x < right() && y < other.bottom()
                    && other.y < bottom();
        }

        /**
         * The empty pixels between the two along the axis on which they lie furthest apart: 0 when they touch, negative
         * when they overlap.
         */
        public int gap(Box other) {
            int dx = Math.max(other.x - right(), x - other.right());
            int dy = Math.max(other.y - bottom(), y - other.bottom());
            return Math.max(dx, dy);
        }

        /** Whether the two do not overlap but have less than {@link #MIN_GAP} between them; never for empty boxes. */
        public boolean tooClose(Box other) {
            if (empty() || other.empty()) {
                return false;
            }
            int gap = gap(other);
            return gap >= 0 && gap < MIN_GAP;
        }

        /** Whether {@code other} lies wholly inside this box. */
        public boolean contains(Box other) {
            return other.x >= x && other.y >= y && other.right() <= right() && other.bottom() <= bottom();
        }

        /** Whether it lies wholly on a screen {@code screenWidth} by {@code screenHeight}. */
        public boolean inside(int screenWidth, int screenHeight) {
            return x >= 0 && y >= 0 && right() <= screenWidth && bottom() <= screenHeight;
        }
    }

    /**
     * What is wrong with a layout on a screen {@code screenWidth} by {@code screenHeight}: every box in {@code panels}
     * or {@code widgets} that leaves the screen, and every pair of {@code widgets} that overlap or lie less than
     * {@link #MIN_GAP} apart. Panels may hold widgets, so they are only checked against the screen's edges. Empty when
     * all is well.
     */
    public static List<String> problems(int screenWidth, int screenHeight, List<Box> panels, List<Box> widgets) {
        return problems(screenWidth, screenHeight, panels, widgets, List.of());
    }

    /**
     * {@link #problems(int, int, List, List)} with the runs of text the screen draws: a run that leaves the screen,
     * that overlaps another run or a widget it does not lie wholly inside, or that comes less than {@link #MIN_GAP}
     * near one, is reported too. A run inside a widget is the widget's own label or row.
     */
    public static List<String> problems(int screenWidth, int screenHeight, List<Box> panels, List<Box> widgets,
            List<Box> texts) {
        List<String> out = new ArrayList<>();
        for (Box box : panels) {
            offScreen(box, screenWidth, screenHeight, out);
        }
        for (int i = 0; i < widgets.size(); i++) {
            Box box = widgets.get(i);
            offScreen(box, screenWidth, screenHeight, out);
            for (int j = i + 1; j < widgets.size(); j++) {
                pair(box, widgets.get(j), out);
            }
        }
        for (int i = 0; i < texts.size(); i++) {
            Box text = texts.get(i);
            offScreen(text, screenWidth, screenHeight, out);
            for (Box widget : widgets) {
                if (!widget.contains(text)) {
                    pair(text, widget, out);
                }
            }
            for (int j = i + 1; j < texts.size(); j++) {
                pair(text, texts.get(j), out);
            }
        }
        return out;
    }

    private static void pair(Box a, Box b, List<String> out) {
        if (a.overlaps(b)) {
            out.add(a.name() + " overlaps " + b.name());
        } else if (a.tooClose(b)) {
            out.add(a.name() + " is " + a.gap(b) + " px from " + b.name());
        }
    }

    private static void offScreen(Box box, int screenWidth, int screenHeight, List<String> out) {
        if (!box.empty() && !box.inside(screenWidth, screenHeight)) {
            out.add(box.name() + " at " + box.x() + "," + box.y() + " size " + box.width() + "x" + box.height()
                    + " leaves the " + screenWidth + "x" + screenHeight + " screen");
        }
    }

    /**
     * Where a panel {@code size} long starts on an axis {@code available} long when a strip {@code header} long sticks
     * out before it (a title tab above a panel): centred while the strip fits too; otherwise the panel stays wholly on
     * the screen and the strip gets what is left; a panel longer than the screen is centred like vanilla's.
     */
    public static int place(int available, int size, int header) {
        int free = available - size;
        if (free >= 2 * header) {
            return free / 2;
        }
        if (free >= header) {
            return header;
        }
        return free >= 0 ? free : free / 2;
    }

    /** How many rows {@code rowHeight} tall fit in {@code room}, kept between {@code min} and {@code max}. */
    public static int rows(int room, int rowHeight, int min, int max) {
        return Math.clamp(rowHeight <= 0 ? max : room / rowHeight, min, max);
    }

    /**
     * Starts recording the runs of text {@link TextScale} draws, until {@link #stopTexts}. Lib's dev check records one
     * frame after a screen lays itself out; nothing is recorded or allocated otherwise. Client thread.
     */
    @ApiStatus.Internal
    public static void recordTexts() {
        recorded = new ArrayList<>();
    }

    /** Stops recording and returns the runs recorded since {@link #recordTexts}; empty when none was started. */
    @ApiStatus.Internal
    public static List<Box> stopTexts() {
        List<Box> out = recorded;
        recorded = null;
        return out == null ? List.of() : out;
    }

    /** Whether runs of text are being recorded: one static read, so drawing text costs nothing extra otherwise. */
    static boolean recording() {
        return recorded != null;
    }

    /**
     * Records a run of {@code text} covering the box, in screen coordinates, while recording; only the part inside the
     * clip rectangle ({@code clipLeft} to {@code clipBottom}, exclusive) counts, as the rest is not drawn.
     */
    static void text(String text, int x, int y, int width, int height, int clipLeft, int clipTop, int clipRight,
            int clipBottom) {
        int left = Math.max(x, clipLeft);
        int top = Math.max(y, clipTop);
        int right = Math.min(x + width, clipRight);
        int bottom = Math.min(y + height, clipBottom);
        if (right > left && bottom > top) {
            text(text, left, top, right - left, bottom - top);
        }
    }

    /** Records a run of {@code text} covering the box, in screen coordinates, while recording. */
    static void text(String text, int x, int y, int width, int height) {
        List<Box> out = recorded;
        if (out != null && width > 0 && !text.isBlank()) {
            out.add(new Box("text \"" + text + "\"", x, y, width, height));
        }
    }

    /** The boxes of the visible widgets among {@code children}, named by their class and message. */
    public static List<Box> widgets(List<? extends GuiEventListener> children) {
        List<Box> out = new ArrayList<>(children.size());
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget widget && widget.visible) {
                out.add(new Box(widget.getClass().getSimpleName() + " \"" + widget.getMessage().getString() + "\"",
                        widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
            }
        }
        return out;
    }
}
