package dev.silencebound.maxtech.lib.api.machine;

import dev.silencebound.maxtech.lib.api.menu.MenuChoice;

/**
 * What a machine in {@link RedstoneMode#PULSE} does with a rising edge that arrives while a run goes on or another edge
 * waits (owner, 2026-12-08): drop it ({@link #DROP}, the default) or queue it for a later run ({@link #QUEUE}, at most
 * {@link RedstoneControl#MAX_QUEUED}). Saves use {@link #serializedName()}. Immutable; any thread.
 */
public enum PulseOverflow implements MenuChoice {
    /** An edge during a run, or while another waits, is ignored; the default. */
    DROP("drop"),
    /** Each edge counts one run, started once the runs before it finished. */
    QUEUE("queue");

    private final String name;

    PulseOverflow(String name) {
        this.name = name;
    }

    /** The fixed name in saves. */
    public String serializedName() {
        return name;
    }

    /** The overflow saved as {@code name}; {@link #DROP} for an unknown name. */
    public static PulseOverflow byName(String name) {
        return QUEUE.name.equals(name) ? QUEUE : DROP;
    }

    /** {@code maxtech_lib.gui.redstone.overflow.<name>}; the hint is that plus ".hint". */
    @Override
    public String translationKey() {
        return RedstoneMode.BUTTON_KEY + ".overflow." + name;
    }
}
