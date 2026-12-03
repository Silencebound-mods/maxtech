package dev.silencebound.maxtech.lib.logic;

import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import org.jspecify.annotations.Nullable;

/**
 * The text a text slot of a running rule holds ({@link PortType#TEXT}), at most {@link NodeContext#MAX_TEXT}
 * characters, in a buffer made once. {@link #set} copies new characters in only when they differ; {@link #string} makes
 * a {@code String} once per change, for nodes that need one. Server thread only.
 */
public final class LiveText implements CharSequence {
    private final StringBuilder text = new StringBuilder(NodeContext.MAX_TEXT);
    private @Nullable String string;

    LiveText(String initial) {
        set(initial);
    }

    /**
     * Sets the text to {@code value}, cut at {@link NodeContext#MAX_TEXT} characters (one fewer when the cut would
     * split a surrogate pair); whether it changed.
     */
    boolean set(CharSequence value) {
        int length = cut(value);
        if (length == text.length()) {
            boolean same = true;
            for (int i = 0; i < length; i++) {
                if (text.charAt(i) != value.charAt(i)) {
                    same = false;
                    break;
                }
            }
            if (same) {
                return false;
            }
        }
        text.setLength(0);
        text.append(value, 0, length);
        string = null;
        return true;
    }

    /** How many characters of {@code value} a text keeps. */
    static int cut(CharSequence value) {
        int length = Math.min(value.length(), NodeContext.MAX_TEXT);
        if (length < value.length() && length > 0 && Character.isHighSurrogate(value.charAt(length - 1))) {
            length--;
        }
        return length;
    }

    /** The text as a {@code String}; the same instance until it changes. */
    public String string() {
        String made = string;
        if (made == null) {
            made = text.toString();
            string = made;
        }
        return made;
    }

    @Override
    public int length() {
        return text.length();
    }

    @Override
    public char charAt(int index) {
        return text.charAt(index);
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        return text.subSequence(start, end);
    }

    @Override
    public String toString() {
        return string();
    }
}
