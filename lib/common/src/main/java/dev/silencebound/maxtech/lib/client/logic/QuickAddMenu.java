package dev.silencebound.maxtech.lib.client.logic;

import com.mojang.blaze3d.platform.InputConstants;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.lib.api.client.gui.Motion;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.editor.EditorLang;
import dev.silencebound.maxtech.lib.logic.editor.Palette;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.I18n;
import org.jspecify.annotations.Nullable;

/**
 * The small search box the canvas opens for quick-add: dragging a wire out of a port onto empty canvas lists only the
 * nodes that can take it, a double click on empty canvas lists every node. Typing filters ({@link Palette#search}), the
 * arrow keys and the wheel move through the rows, Enter or a click picks one, Escape or a click elsewhere closes it. It
 * remembers where the wire was dropped (canvas units) so the pick lands there. Positions are screen units inside the
 * canvas's view. The caret blinks only while the player's motion level allows it. Client thread only.
 */
final class QuickAddMenu {
    static final int WIDTH = 150;
    /** Rows shown at once; the rest scroll. */
    static final int ROWS = 7;
    private static final int BAR = Accent.ROW + 2;
    private static final int MAX_QUERY = 24;

    private boolean open;
    private boolean fromWire;
    private List<NodeType> candidates = List.of();
    private List<NodeType> shown = List.of();
    private String query = "";
    private int selected;
    private int scroll;
    private int x;
    private int y;
    private int width = WIDTH;
    private int height;
    private Function<NodeType, String> titles = NodeType::id;
    private double dropX;
    private double dropY;
    private int markColour;

    boolean isOpen() {
        return open;
    }

    /** Whether the list holds only nodes that fit a wire (false: every node). */
    boolean fromWire() {
        return fromWire;
    }

    double dropX() {
        return dropX;
    }

    double dropY() {
        return dropY;
    }

    String query() {
        return query;
    }

    List<NodeType> shown() {
        return shown;
    }

    int selected() {
        return selected;
    }

    void close() {
        open = false;
    }

    /**
     * Opens the box listing {@code types}, with its corner near screen point ({@code sx}, {@code sy}) but inside the
     * view, remembering canvas point ({@code dropX}, {@code dropY}).
     */
    void open(List<NodeType> types, boolean wire, int markColour, double dropX, double dropY, int sx, int sy, int viewX,
            int viewY, int viewWidth, int viewHeight, Function<NodeType, String> title) {
        this.open = true;
        this.fromWire = wire;
        this.candidates = types;
        this.query = "";
        this.dropX = dropX;
        this.dropY = dropY;
        this.markColour = markColour;
        this.titles = title;
        refilter();
        int w = Math.min(WIDTH, viewWidth - 8);
        // Height is fixed for the typing session, so the box does not jump while the list shrinks.
        int h = Math.min(BAR + ROWS * Accent.ROW + 3, viewHeight - 8);
        this.height = h;
        this.x = Math.clamp(sx, viewX + 4, Math.max(viewX + 4, viewX + viewWidth - w - 4));
        this.y = Math.clamp(sy, viewY + 4, Math.max(viewY + 4, viewY + viewHeight - h - 4));
        this.width = w;
    }

    private void refilter() {
        shown = Palette.search(candidates, query, titles);
        selected = 0;
        scroll = 0;
    }

    private int visibleRows() {
        return Math.max(1, (height - BAR - 3) / Accent.ROW);
    }

    boolean contains(double ux, double uy) {
        return open && ux >= x && uy >= y && ux < x + width && uy < y + height;
    }

    /** A character typed; true when the box took it. */
    boolean charTyped(int codepoint) {
        if (!open) {
            return false;
        }
        if (codepoint >= ' ' && codepoint != 127 && codepoint != 167 && query.length() < MAX_QUERY) {
            query += Character.toString(codepoint);
            refilter();
        }
        return true;
    }

    /** Keys while open (Escape included); returns the picked node type on Enter, else null. The box takes every key. */
    @Nullable
    NodeType key(int key) {
        if (!open) {
            return null;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            open = false;
        } else if (key == InputConstants.KEY_BACKSPACE) {
            if (!query.isEmpty()) {
                query = query.substring(0, query.length() - 1);
                refilter();
            }
        } else if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) {
            move(key == InputConstants.KEY_DOWN ? 1 : -1);
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (!shown.isEmpty()) {
                open = false;
                return shown.get(selected);
            }
        }
        return null;
    }

    private void move(int by) {
        if (shown.isEmpty()) {
            return;
        }
        selected = Math.floorMod(selected + by, shown.size());
        int rows = visibleRows();
        if (selected < scroll) {
            scroll = selected;
        } else if (selected >= scroll + rows) {
            scroll = selected - rows + 1;
        }
    }

    void scrolled(double scrollY) {
        int max = Math.max(0, shown.size() - visibleRows());
        scroll = Math.clamp(scroll - (long) Math.signum(scrollY), 0, max);
    }

    /** A left click: the picked node type, or null. A click outside closes the box; one inside on no row keeps it. */
    @Nullable
    NodeType click(double ux, double uy) {
        if (!open) {
            return null;
        }
        if (!contains(ux, uy)) {
            open = false;
            return null;
        }
        int row = (int) Math.floor((uy - (y + BAR)) / Accent.ROW);
        int index = scroll + row;
        if (uy >= y + BAR && row < visibleRows() && index >= 0 && index < shown.size()) {
            open = false;
            return shown.get(index);
        }
        return null;
    }

    void draw(GuiGraphicsExtractor graphics, Font font, int mx, int my) {
        if (!open) {
            return;
        }
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, AccentFrame.outline());
        graphics.fill(x, y, x + width, y + height, AccentFrame.graphite());
        graphics.outline(x, y, width, height, AccentFrame.accent());
        // The search line: a well with the wire's colour mark, the text and a caret.
        graphics.fill(x + 2, y + 2, x + width - 2, y + BAR - 1, AccentFrame.slot());
        if (fromWire) {
            graphics.fill(x + 4, y + 5, x + 8, y + 9, markColour);
        }
        int textX = x + (fromWire ? 11 : 5);
        int room = x + width - 5 - textX;
        if (query.isEmpty()) {
            TextScale.text(graphics, font, TextFit.fit(I18n.get(EditorLang.QUICK_SEARCH), room, font::width), textX,
                    y + 4, AccentFrame.label(), false);
        } else {
            String shownText = TextFit.fit(query, room - 4, font::width);
            TextScale.text(graphics, font, shownText, textX, y + 4, AccentFrame.text(), false);
        }
        boolean caret = !Motion.level().transitions() || Motion.now() / 500 % 2 == 0;
        if (caret) {
            int cx = textX + (query.isEmpty() ? 0 : Math.min(room - 3, font.width(query)) + 1);
            graphics.fill(cx, y + 3, cx + 1, y + BAR - 3, AccentFrame.text());
        }
        if (shown.isEmpty()) {
            TextScale.text(graphics, font, TextFit.fit(I18n.get(EditorLang.QUICK_NONE), width - 8, font::width), x + 4,
                    y + BAR + 3, AccentFrame.label(), false);
            return;
        }
        int rows = visibleRows();
        int hovered = contains(mx, my) && my >= y + BAR ? (my - (y + BAR)) / Accent.ROW : -1;
        for (int i = 0; i < rows && scroll + i < shown.size(); i++) {
            NodeType type = shown.get(scroll + i);
            int ry = y + BAR + i * Accent.ROW;
            if (scroll + i == selected) {
                graphics.fill(x + 1, ry, x + width - 1, ry + Accent.ROW, AccentFrame.accentDim());
            } else if (i == hovered) {
                graphics.fill(x + 1, ry, x + width - 1, ry + Accent.ROW, 0x30FFFFFF);
            }
            graphics.fill(x + 4, ry + 5, x + 7, ry + 8, NodeArt.categoryColour(NodeLook.category(type)));
            TextScale.text(graphics, font, TextFit.fit(titles.apply(type), width - 18, font::width), x + 10,
                    ry + (Accent.ROW - 8) / 2, AccentFrame.text(), false);
        }
        if (shown.size() > rows) {
            int track = rows * Accent.ROW;
            int bar = Math.max(4, track * rows / shown.size());
            int top = y + BAR + (track - bar) * scroll / Math.max(1, shown.size() - rows);
            graphics.fill(x + width - 3, top, x + width - 1, top + bar, AccentFrame.accent());
        }
    }
}
