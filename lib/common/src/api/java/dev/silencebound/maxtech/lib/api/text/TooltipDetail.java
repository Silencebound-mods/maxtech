package dev.silencebound.maxtech.lib.api.text;

import org.jetbrains.annotations.ApiStatus;

/**
 * A detail level of a {@link TooltipBuilder} tooltip: rows added under it show in a drawn tooltip only while its key is
 * held, and a dim last line names the key while there is more to see. Ctrl shows the Shift rows too. Text-only views
 * (search, Jade, the server) get every row whatever is held.
 */
@ApiStatus.Experimental
public enum TooltipDetail {
    /** Details: the item's parts and further stats, shown while Shift is held. */
    SHIFT(1, "tooltip.maxtech_lib.key.shift", "tooltip.maxtech_lib.hint.shift"),
    /** Technical numbers, shown while Ctrl is held. */
    CTRL(2, "tooltip.maxtech_lib.key.ctrl", "tooltip.maxtech_lib.hint.ctrl");

    private final int level;
    private final String keyNameKey;
    private final String hintKey;

    TooltipDetail(int level, String keyNameKey, String hintKey) {
        this.level = level;
        this.keyNameKey = keyNameKey;
        this.hintKey = hintKey;
    }

    /** The level as a number: 0 is always shown, 1 with Shift, 2 with Ctrl. */
    public int level() {
        return level;
    }

    /** The lang key of the key's name ("Shift"). */
    public String keyNameKey() {
        return keyNameKey;
    }

    /** The lang key of the hint line; its one argument is the key's name ("Hold %s for details"). */
    public String hintKey() {
        return hintKey;
    }

    /**
     * The level a drawn tooltip shows while these keys are held.
     *
     * @return 2 with Ctrl, 1 with Shift alone, else 0
     */
    public static int levelFor(boolean shift, boolean ctrl) {
        return ctrl ? CTRL.level : shift ? SHIFT.level : 0;
    }
}
