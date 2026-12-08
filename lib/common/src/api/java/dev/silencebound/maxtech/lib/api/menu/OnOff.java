package dev.silencebound.maxtech.lib.api.menu;

/**
 * The two choices of a toggle row ({@link MenuDefinition.Builder#toggle}): a compact cycle button showing "Off" or
 * "On". The tooltip of a toggle row says what the row does through the row's own hint, so the choices have no hint
 * lines of their own. Immutable; any thread.
 */
public enum OnOff implements MenuChoice {
    /** Turned off. */
    OFF("gui.maxtech_lib.off"),
    /** Turned on. */
    ON("gui.maxtech_lib.on");

    private final String key;

    OnOff(String key) {
        this.key = key;
    }

    /** {@link #ON} for true, {@link #OFF} for false. */
    public static OnOff of(boolean on) {
        return on ? ON : OFF;
    }

    /** Whether this is {@link #ON}. */
    public boolean on() {
        return this == ON;
    }

    @Override
    public String translationKey() {
        return key;
    }
}
