package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import java.util.Locale;

/**
 * Why a detected recipe, or an enabled one taken from detection, cannot run; the book shows it greyed with the reason.
 * Payloads send {@link #id()}.
 */
public enum DetectReason {
    /**
     * No worker on the network runs its worker type: no Crafter for a stonecutter recipe, a block no interface fills.
     */
    NO_WORKER(0),
    /** It takes chemicals and Storage's chemical type is not installed. */
    NEEDS_CHEMICALS(1),
    /** An input is something the network cannot hold (energy, an unknown resource). */
    UNSUPPORTED_INPUT(2),
    /** It was enabled, but its game recipe is gone after a datapack reload; it stays in the book and is not planned. */
    MISSING(3),
    /** It makes more outputs than a book recipe holds ({@link PatternCodecs#MAX_OUTPUTS}). */
    TOO_MANY_OUTPUTS(4);

    private final int id;

    DetectReason(int id) {
        this.id = id;
    }

    /** The id payloads send. */
    public int id() {
        return id;
    }

    /** Lang key of the reason line: {@code gui.maxtech_storage.recipe_book.detect.<name>}. */
    public String key() {
        return "gui." + MaxtechStorage.MOD_ID + ".recipe_book.detect." + name().toLowerCase(Locale.ROOT);
    }

    /** The reason with {@link #id()} {@code id}; {@link #UNSUPPORTED_INPUT} for an unknown one (client data). */
    public static DetectReason byId(int id) {
        for (DetectReason reason : values()) {
            if (reason.id == id) {
                return reason;
            }
        }
        return UNSUPPORTED_INPUT;
    }
}
