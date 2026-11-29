// port-override: base=395a19bd24479a1d
package dev.silencebound.maxtech.storage.display.client;

import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractScrollWidget;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.Whence;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;

/**
 * The template editor's text box: vanilla's multi-line text field drawn like {@code MultiLineEditBox}, but with the
 * cursor known, so the editor can complete the word at it and put its suggestions under it (vanilla's box keeps its
 * field private). The visible lines, the cursor and the selection are measured again only after input, never per frame.
 * Client only.
 * <p>
 * 1.21.1 port: built on 1.21.1's {@code AbstractScrollWidget} and drawn as 1.21.1's {@code MultiLineEditBox} draws
 * (26.1's {@code AbstractTextAreaWidget}, cursor shapes, IME pre-edit and I-beam pointer do not exist); a double click
 * places the cursor instead of selecting the word, as 1.21.1's field has no word selection.
 */
final class TemplateEditBox extends AbstractScrollWidget {
    private static final int LINE = 9;
    private static final int COUNT_COLOUR = 0xFFA0A0A0;
    private static final int HIGHLIGHT = 0xFF0000FF;

    private final Font font;
    private final Field field;
    private final int textColour;
    private final int cursorColour;
    private long focusedTime = Util.getMillis();
    private boolean dirty = true;
    private String[] lines = new String[0];
    private int cursorLine;
    private int cursorX;
    /** Selected spans per line in font pixels, {@code left, right} each; -1 for none. */
    private int[] selection = new int[0];
    private Component count = Component.empty();

    TemplateEditBox(Font font, int x, int y, int width, int height, Component narration, int textColour,
            int cursorColour) {
        super(x, y, width, height, narration);
        this.font = font;
        this.textColour = textColour;
        this.cursorColour = cursorColour;
        this.field = new Field(font, width - totalInnerPadding());
        field.setCursorListener(this::cursorMoved);
    }

    void setCharacterLimit(int limit) {
        field.setCharacterLimit(limit);
        dirty = true;
    }

    void setValueListener(Consumer<String> listener) {
        field.setValueListener(value -> {
            dirty = true;
            listener.accept(value);
        });
    }

    String getValue() {
        return field.value();
    }

    void setValue(String value) {
        field.setValue(value);
        dirty = true;
    }

    int cursor() {
        return field.cursor();
    }

    /** Replaces the text from {@code start} to the cursor with {@code text}, the cursor after it. */
    void replaceBeforeCursor(int start, String text) {
        int end = field.cursor();
        field.setSelecting(false);
        field.seekCursor(Whence.ABSOLUTE, start);
        field.setSelecting(true);
        field.seekCursor(Whence.ABSOLUTE, end);
        field.insertText(text);
        field.setSelecting(false);
        dirty = true;
    }

    /** The cursor's left edge on the screen. */
    int cursorScreenX() {
        refresh();
        return getX() + innerPadding() + cursorX;
    }

    /** The bottom of the cursor's line on the screen, scrolled; may lie outside the box. */
    int cursorScreenBottom() {
        refresh();
        return getY() + innerPadding() + (cursorLine + 1) * LINE - (int) scrollAmount();
    }

    private void cursorMoved() {
        dirty = true;
        scrollToCursor();
    }

    /** Measures the lines, the cursor and the selection again after input. */
    private void refresh() {
        if (!dirty) {
            return;
        }
        dirty = false;
        String value = field.value();
        int size = field.getLineCount();
        lines = new String[size];
        selection = new int[size * 2];
        int cursor = field.cursor();
        int from = field.selectionBegin();
        int to = field.selectionEnd();
        cursorLine = 0;
        cursorX = 0;
        for (int i = 0; i < size; i++) {
            int begin = field.lineBegin(i);
            int end = field.lineEnd(i);
            lines[i] = value.substring(begin, end);
            if (cursor >= begin && cursor <= end) {
                cursorLine = i;
                cursorX = font.width(value.substring(begin, cursor));
            }
            selection[i * 2] = -1;
            if (from != to && from <= end && to >= begin) {
                int left = font.width(value.substring(begin, Math.max(from, begin)));
                int right = to > end ? width - innerPadding() : font.width(value.substring(begin, Math.min(to, end)));
                selection[i * 2] = left;
                selection[i * 2 + 1] = right;
            }
        }
        count = field.hasCharacterLimit()
                ? Component.translatable("gui.multiLineEditBox.character_limit", value.length(), field.characterLimit())
                : Component.empty();
    }

    @Override
    public void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.translatable("gui.narrate.editBox", getMessage(), getValue()));
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) {
            return true;
        }
        if (withinContentAreaPoint(x, y) && button == 0) {
            field.setSelecting(Screen.hasShiftDown());
            seekCursorScreen(x, y);
            dirty = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (super.mouseDragged(x, y, button, dx, dy)) {
            return true;
        }
        if (withinContentAreaPoint(x, y) && button == 0) {
            field.setSelecting(true);
            seekCursorScreen(x, y);
            field.setSelecting(Screen.hasShiftDown());
            dirty = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        boolean used = field.keyPressed(key);
        dirty = true;
        return used;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (visible && isFocused() && StringUtil.isAllowedChatCharacter(c)) {
            field.insertText(Character.toString(c));
            dirty = true;
            return true;
        }
        return false;
    }

    @Override
    protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        refresh();
        int left = getX() + innerPadding();
        int top = getY() + innerPadding();
        for (int i = 0; i < lines.length; i++) {
            int y = top + i * LINE;
            if (withinContentAreaTopBottom(y, y + LINE)) {
                graphics.drawString(font, lines[i], left, y, textColour, false);
                if (selection[i * 2] >= 0) {
                    graphics.fill(RenderType.guiTextHighlight(), left + selection[i * 2], y,
                            left + selection[i * 2 + 1], y + LINE, HIGHLIGHT);
                }
            }
        }
        int cursorY = top + cursorLine * LINE;
        boolean blink = (Util.getMillis() - focusedTime) / 300L % 2L == 0L;
        if (isFocused() && blink && withinContentAreaTopBottom(cursorY, cursorY + LINE)) {
            if (field.cursor() < field.value().length()) {
                graphics.fill(left + cursorX - 1, cursorY - 1, left + cursorX, cursorY + 1 + LINE, cursorColour);
            } else {
                graphics.drawString(font, "_", left + cursorX, cursorY, cursorColour, false);
            }
        }
    }

    @Override
    protected void renderDecorations(GuiGraphics graphics) {
        super.renderDecorations(graphics);
        if (field.hasCharacterLimit()) {
            refresh();
            graphics.drawString(font, count, getX() + width - font.width(count), getY() + height + 4, COUNT_COLOUR);
        }
    }

    @Override
    public int getInnerHeight() {
        return LINE * field.getLineCount();
    }

    @Override
    protected boolean scrollbarVisible() {
        return field.getLineCount() > (height - totalInnerPadding()) / (double) LINE;
    }

    @Override
    protected double scrollRate() {
        return LINE / 2.0;
    }

    private void scrollToCursor() {
        double scroll = scrollAmount();
        int line = field.getLineAtCursor();
        int firstVisible = (int) (scroll / LINE);
        int lastVisible = (int) ((scroll + height) / LINE) - 1;
        if (field.cursor() <= field.lineBegin(Math.clamp(firstVisible, 0, field.getLineCount() - 1))) {
            scroll = line * LINE;
        } else if (field.cursor() > field.lineEnd(Math.clamp(lastVisible, 0, field.getLineCount() - 1))) {
            scroll = line * LINE - height + LINE + totalInnerPadding();
        }
        setScrollAmount(scroll);
    }

    private void seekCursorScreen(double x, double y) {
        field.seekCursorToPoint(x - getX() - innerPadding(), y - getY() - innerPadding() + scrollAmount());
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (focused) {
            focusedTime = Util.getMillis();
        }
    }

    /** Vanilla's field with its line and selection bounds readable (its line type is protected). */
    private static final class Field extends MultilineTextField {
        Field(Font font, int width) {
            super(font, width);
        }

        int lineBegin(int line) {
            return getLineView(line).beginIndex();
        }

        int lineEnd(int line) {
            return getLineView(line).endIndex();
        }

        int selectionBegin() {
            return getSelected().beginIndex();
        }

        int selectionEnd() {
            return getSelected().endIndex();
        }
    }
}
