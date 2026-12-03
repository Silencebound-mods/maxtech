package dev.silencebound.maxtech.lib.api.client.gui;

import org.jetbrains.annotations.ApiStatus;

/**
 * How much MaxTech screens animate, picked in Lib's client config ({@code gui.motion}) or the settings button in a
 * MaxTech screen's corner. The same widgets run at every level; a level only sets durations to zero ({@link Motion}).
 * Any thread.
 */
@ApiStatus.Experimental
public enum GuiMotion {
    /** Hover fades, button presses, tab slides, bars that ease; the default. */
    FULL("full"),
    /** Hover fades and button presses only. */
    MINIMAL("minimal"),
    /** Nothing moves. */
    OFF("off");

    /** The constants, kept so resolving a config value every frame copies no array. */
    private static final GuiMotion[] ALL = values();

    private final String configName;

    GuiMotion(String configName) {
        this.configName = configName;
    }

    /** The value in the config file. */
    public String configName() {
        return configName;
    }

    /** Whether hovers fade and buttons press down. */
    public boolean hovers() {
        return this != OFF;
    }

    /** Whether tabs slide and bars ease to new values. */
    public boolean transitions() {
        return this == FULL;
    }

    /** The level a config value names; anything unknown is {@link #FULL}. */
    public static GuiMotion fromConfig(String value) {
        for (GuiMotion motion : ALL) {
            if (motion.configName.equals(value)) {
                return motion;
            }
        }
        return FULL;
    }
}
