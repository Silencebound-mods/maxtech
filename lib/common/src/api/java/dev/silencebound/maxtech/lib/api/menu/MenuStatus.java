package dev.silencebound.maxtech.lib.api.menu;

/**
 * A state a {@link Layout#status} line shows: an enum implements it, and the line draws a dot in the tone's colour and
 * the constant's text. A constant with an empty {@link #translationKey()} draws nothing, no dot and no text, for a line
 * that has nothing to say in some states. Implementations are enum constants, so immutable; any thread.
 */
public interface MenuStatus {
    /** The lang key of the text shown for this state; empty for a state whose line draws nothing. Never null. */
    String translationKey();

    /**
     * True if the line is drawn (dot and text): the {@link #translationKey()} is not empty. False leaves the line's box
     * blank and out of the screen's narration (Lib 0.53.0).
     */
    default boolean shown() {
        return !translationKey().isEmpty();
    }

    /** The colour of the dot. */
    Tone tone();

    /** A dot's colour; the same four as the client's {@code AccentStatus}. */
    enum Tone {
        /** Running, online, done: green. */
        OK,
        /** Paused, waiting, low: amber. */
        WARN,
        /** Failed or broken; needs the player: red. */
        ERROR,
        /** Switched off or unknown: grey. */
        OFF
    }
}
