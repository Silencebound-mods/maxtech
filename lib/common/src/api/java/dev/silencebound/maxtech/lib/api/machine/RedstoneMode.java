package dev.silencebound.maxtech.lib.api.machine;

import dev.silencebound.maxtech.lib.api.menu.MenuChoice;

/**
 * When a machine may run by the redstone signal at it (owner, 2026-12-08): whatever the signal ({@link #IGNORE}, the
 * default), only with a signal, only without one, or one run per rising edge ({@link #PULSE}, only on machines whose
 * {@link RedstoneControl} offers it). {@link RedstoneControl} holds a machine's mode. Saves use
 * {@link #serializedName()}, never the ordinal; {@link #byName} also reads the names of Lib 0.58 and earlier
 * ({@code always}, {@code high}, {@code low}). Menus sync the ordinal, which is the same on both sides of one build.
 * The order is the cycle a {@code Layout.cycleButton} steps through. Immutable; any thread.
 */
public enum RedstoneMode implements MenuChoice {
    /** Runs whatever the signal; the default. */
    IGNORE("ignore"),
    /** Runs only while the machine gets a redstone signal. */
    WITH_SIGNAL("with_signal"),
    /** Runs only while the machine gets no redstone signal. */
    WITHOUT_SIGNAL("without_signal"),
    /** Starts one run per rising edge of the signal; see {@link RedstoneControl#tryStartRun()}. */
    PULSE("pulse");

    /**
     * The lang key of a redstone cycle button's tooltip line, with the mode's name as its {@code %s}: pass it to
     * {@code Layout.cycleButton}.
     */
    public static final String BUTTON_KEY = "maxtech_lib.gui.redstone";

    private final String name;

    RedstoneMode(String name) {
        this.name = name;
    }

    /** The mode's fixed name in saves. */
    public String serializedName() {
        return name;
    }

    /**
     * The mode saved as {@code name}. The names of Lib 0.58 and earlier load as their new modes ({@code always} as
     * {@link #IGNORE}, {@code high} as {@link #WITH_SIGNAL}, {@code low} as {@link #WITHOUT_SIGNAL}); an unknown name,
     * and the removed {@code never}, as {@link #IGNORE}.
     */
    public static RedstoneMode byName(String name) {
        for (RedstoneMode mode : values()) {
            if (mode.name.equals(name)) {
                return mode;
            }
        }
        return switch (name) {
            case "high" -> WITH_SIGNAL;
            case "low" -> WITHOUT_SIGNAL;
            default -> IGNORE;
        };
    }

    /** {@code maxtech_lib.gui.redstone.<name>}; the hint is that plus ".hint". */
    @Override
    public String translationKey() {
        return BUTTON_KEY + "." + name;
    }
}
