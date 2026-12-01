package dev.silencebound.maxtech.storage.terminal;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * How tall the terminal screen's item grid is: {@link #SMALL} the base layout, {@link #MEDIUM} and {@link #TALL} a
 * fixed {@link TerminalLayout#MEDIUM_EXTRA_ROWS} and {@link TerminalLayout#TALL_EXTRA_ROWS} more rows (the same step
 * each time), {@link #FIT} as many rows as fit the window, one more for every row of height it gains. No size makes the
 * screen taller than the window ({@link TerminalLayout#extraRows}). The player cycles it with the button beside the
 * sort buttons; {@link TerminalPrefs} keeps one per {@link TerminalKind}.
 */
public enum TerminalSize {
    SMALL, MEDIUM, TALL, FIT;

    /** The size the button switches to: forward small, medium, tall, fit, small; back the other way. */
    public TerminalSize step(boolean forward) {
        return switch (this) {
            case SMALL -> forward ? MEDIUM : FIT;
            case MEDIUM -> forward ? TALL : SMALL;
            case TALL -> forward ? FIT : MEDIUM;
            case FIT -> forward ? SMALL : TALL;
        };
    }

    /** The name saved in the prefs file. */
    public String serialName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The size saved as {@code name}; {@link #SMALL} for a missing or unknown one. */
    public static TerminalSize bySerialName(@Nullable String name) {
        for (TerminalSize size : values()) {
            if (size.serialName().equals(name)) {
                return size;
            }
        }
        return SMALL;
    }

    /**
     * The size an old prefs file's {@code name} stands for: the old tall (three more rows) is now medium and the old
     * fill is fit; small is unchanged, and an unknown name is small.
     */
    public static TerminalSize fromLegacy(@Nullable String name) {
        if ("tall".equals(name)) {
            return MEDIUM;
        }
        return "fill".equals(name) ? FIT : SMALL;
    }
}
