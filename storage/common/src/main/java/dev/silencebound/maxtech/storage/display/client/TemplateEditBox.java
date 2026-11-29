package dev.silencebound.maxtech.storage.display.client;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractTextAreaWidget;
import net.minecraft.client.gui.components.IMEPreeditOverlay;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.TextCursorUtils;
import net.minecraft.client.gui.components.Whence;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * The template editor's text box: vanilla's multi-line text field drawn like {@code MultiLineEditBox}, but with the
 * cursor known, so the editor can complete the word at it and put its suggestions under it (vanilla's box keeps its
 * field private). The visible lines, the cursor and the selection are measured again only after input, never per frame.
 * Client only.
 */
final class TemplateEditBox extends AbstractTextAreaWidget {
    private static final int LINE = 9;
    private static final int COUNT_COLOUR = 0xFFA0A0A0;

    private final Font font;
    private final Field field;
    private final int textColour;
    private final int cursorColour;
    private @Nullable IMEPreeditOverlay preedit;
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
        super(x, y, width, height, narration, AbstractScrollArea.defaultSettings(LINE / 2), true, true);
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
        field.setValue(value, true);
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
        return getInnerLeft() + cursorX;
    }

    /** The bottom of the cursor's line on the screen, scrolled; may lie outside the box. */
    int cursorScreenBottom() {
        refresh();
        return getInnerTop() + (cursorLine + 1) * LINE - (int) scrollAmount();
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
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (doubleClick) {
            field.selectWordAtCursor();
        } else {
            field.setSelecting(event.hasShiftDown());
            seekCursorScreen(event.x(), event.y());
        }
        dirty = true;
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        field.setSelecting(true);
        seekCursorScreen(event.x(), event.y());
        field.setSelecting(event.hasShiftDown());
        dirty = true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        boolean used = field.keyPressed(event);
        dirty = true;
        return used;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (visible && isFocused() && event.isAllowedChatCharacter()) {
            field.insertText(event.codepointAsString());
            dirty = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean preeditUpdated(@Nullable PreeditEvent event) {
        preedit = event != null ? new IMEPreeditOverlay(event, font, LINE + 1) : null;
        return true;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        refresh();
        int left = getInnerLeft();
        int top = getInnerTop();
        for (int i = 0; i < lines.length; i++) {
            int y = top + i * LINE;
            if (withinContentAreaTopBottom(y, y + LINE)) {
                graphics.text(font, lines[i], left, y, textColour, false);
                if (selection[i * 2] >= 0) {
                    graphics.textHighlight(left + selection[i * 2], y, left + selection[i * 2 + 1], y + LINE, true);
                }
            }
        }
        int cursorY = top + cursorLine * LINE;
        if (isFocused() && TextCursorUtils.isCursorVisible(Util.getMillis() - focusedTime)
                && withinContentAreaTopBottom(cursorY, cursorY + LINE)) {
            if (field.cursor() < field.value().length()) {
                TextCursorUtils.extractInsertCursor(graphics, left + cursorX, cursorY, cursorColour, LINE + 1);
            } else {
                TextCursorUtils.extractAppendCursor(graphics, font, left + cursorX, cursorY, cursorColour, false);
            }
        }
        if (isHovered()) {
            graphics.requestCursor(CursorTypes.IBEAM);
        }
        IMEPreeditOverlay overlay = preedit;
        if (overlay != null) {
            overlay.updateInputPosition(left + cursorX, cursorY);
            graphics.setPreeditOverlay(overlay);
        }
    }

    @Override
    protected void extractDecorations(GuiGraphicsExtractor graphics) {
        super.extractDecorations(graphics);
        if (field.hasCharacterLimit()) {
            refresh();
            graphics.text(font, count, getX() + width - font.width(count), getY() + height + 4, COUNT_COLOUR);
        }
    }

    @Override
    public int getInnerHeight() {
        return LINE * field.getLineCount();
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
        Minecraft.getInstance().onTextInputFocusChange(this, focused);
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
