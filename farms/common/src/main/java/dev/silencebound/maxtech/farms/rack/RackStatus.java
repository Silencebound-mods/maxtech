package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.lib.api.menu.MenuStatus;

/**
 * The state of one plot of a rack, as the rack screen reads it: a {@link MenuStatus} that is one value of an enum, so
 * the plot's state packs its {@link #ordinal()} ({@link PlotState}) and the client's {@link RackView} looks it up again
 * in the same enum's values. Implemented by {@link PlotStatus} (soil trays) and the stall row's status. Any thread.
 */
public interface RackStatus extends MenuStatus {
    /** The value's place in its enum; what travels to the client. */
    int ordinal();

    /** Whether the plot is growing: the one state that counts as running on the screen's bars. */
    boolean isRunning();

    /** Whether the plot holds nothing, which is no problem outside a zone. */
    boolean isEmpty();
}
