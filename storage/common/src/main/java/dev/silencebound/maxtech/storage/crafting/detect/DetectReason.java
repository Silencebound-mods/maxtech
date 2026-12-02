package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.Locale;

/**
 * Why a detected recipe, or an enabled one taken from detection, cannot run; the book shows it greyed with the reason.
 * Sent by ordinal in payloads, so new reasons go at the end.
 */
public enum DetectReason {
    /**
     * No worker on the network runs its worker type: no Crafter for a stonecutter recipe, a block no interface fills.
     */
    NO_WORKER,
    /** It takes chemicals and Storage's chemical type is not installed. */
    NEEDS_CHEMICALS,
    /** An input is something the network cannot hold (energy, an unknown resource). */
    UNSUPPORTED_INPUT,
    /** It was enabled, but its game recipe is gone after a datapack reload; it stays in the book and is not planned. */
    MISSING;

    private static final DetectReason[] VALUES = values();

    /** Lang key of the reason line: {@code gui.maxtech_storage.recipe_book.detect.<name>}. */
    public String key() {
        return "gui." + MaxtechStorage.MOD_ID + ".recipe_book.detect." + name().toLowerCase(Locale.ROOT);
    }

    /** The reason with ordinal {@code id}; {@link #UNSUPPORTED_INPUT} for an unknown one (client data). */
    public static DetectReason byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : UNSUPPORTED_INPUT;
    }
}
