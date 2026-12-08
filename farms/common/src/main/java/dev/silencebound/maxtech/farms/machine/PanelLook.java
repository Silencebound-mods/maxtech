package dev.silencebound.maxtech.farms.machine;

/**
 * Whether one machine's hologram panel is lit, frame by frame, from its {@link MachineDisplay} and whether the player
 * looks at the machine (owner 2026-12-08): never while the panel is off, always in {@link HologramMode#ALWAYS}, and in
 * {@link HologramMode#LOOKED_AT} while the player looks at any of the machine's blocks and {@link #GRACE_TICKS} after,
 * so moving the crosshair from one block of a vat to the next never blinks it. One per machine on the client, kept with
 * its render state. Client render thread; allocates nothing.
 */
public final class PanelLook {
    /** How long the panel stays lit after the player looks away, in ticks (about a second). */
    public static final int GRACE_TICKS = 20;

    /** Game time the player last looked at the machine; far in the past before the first look. */
    private long lastLooked = Long.MIN_VALUE / 2;

    /** Whether the panel is lit at {@code gameTime}, with the player looking at the machine now or not. */
    public boolean lit(MachineDisplay display, boolean looking, long gameTime) {
        if (looking) {
            lastLooked = gameTime;
        }
        if (!display.hologram()) {
            return false;
        }
        return display.mode() == HologramMode.ALWAYS || gameTime - lastLooked <= GRACE_TICKS;
    }
}
