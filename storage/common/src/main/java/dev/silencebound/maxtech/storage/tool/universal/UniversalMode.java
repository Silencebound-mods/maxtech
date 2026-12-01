package dev.silencebound.maxtech.storage.tool.universal;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** The screens of the universal terminal, one per item it was crafted from. */
public enum UniversalMode {
    /** The wireless terminal's item terminal. */
    TERMINAL,
    /** The crafting tablet's grid. */
    CRAFTING,
    /** The pocket uplink's settings. */
    UPLINK;

    /** The mode's name on buttons and rail rows. */
    public String key() {
        return "gui." + MaxtechStorage.MOD_ID + ".universal_terminal.mode." + name().toLowerCase(Locale.ROOT);
    }

    /** The mode's index, as the switch payload carries it; {@link #byIndex} reads it back. */
    @SuppressWarnings("EnumOrdinal") // the wire index, read back by byIndex in the same order
    public int index() {
        return ordinal();
    }

    /** The mode at {@code index}, or null for an index out of range (a bad packet). */
    public static @Nullable UniversalMode byIndex(int index) {
        UniversalMode[] values = values();
        return index >= 0 && index < values.length ? values[index] : null;
    }
}
