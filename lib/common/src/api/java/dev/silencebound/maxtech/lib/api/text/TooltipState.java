package dev.silencebound.maxtech.lib.api.text;

import org.jetbrains.annotations.ApiStatus;

/**
 * What a {@link TooltipBuilder#state state line} means, shown as its colour: fine, needs the player, or blocked. The
 * colour only repeats the line's words, which must say the same for colour-blind players.
 */
@ApiStatus.Experimental
public enum TooltipState {
    /** Fine: bound, charged, running. Green. */
    OK(0x55FF55),
    /** Needs the player: unbound, low, waiting. Amber. */
    ACTION(0xF0AA3C),
    /** Blocked: locked, empty, broken. Red. */
    BLOCKED(0xFF5555);

    private final int rgb;

    TooltipState(int rgb) {
        this.rgb = rgb;
    }

    /** The line's colour as RGB without alpha. */
    public int rgb() {
        return rgb;
    }
}
