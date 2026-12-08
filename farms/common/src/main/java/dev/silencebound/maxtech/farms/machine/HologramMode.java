package dev.silencebound.maxtech.farms.machine;

import dev.silencebound.maxtech.lib.api.menu.MenuChoice;
import java.util.Locale;

/**
 * When a machine's hologram panel shows while it is turned on (owner 2026-12-08): while the player looks at the machine
 * (and {@link PanelLook#GRACE_TICKS} after), or always within the client's hologram view distance. Saves use the
 * lower-case name, menus the ordinal. Immutable; any thread.
 */
public enum HologramMode implements MenuChoice {
    /** Lit while the player looks at any block of the machine, and a moment after. The default. */
    LOOKED_AT,
    /** Lit whenever it is in view. */
    ALWAYS;

    private final String key = "gui.maxtech_farms.machine.hologram.mode." + name().toLowerCase(Locale.ROOT);

    /** The saved name. */
    public String serializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The mode saved as {@code name}; {@link #LOOKED_AT} for an unknown name. */
    public static HologramMode byName(String name) {
        for (HologramMode mode : values()) {
            if (mode.serializedName().equals(name)) {
                return mode;
            }
        }
        return LOOKED_AT;
    }

    @Override
    public String translationKey() {
        return key;
    }
}
