package dev.silencebound.maxtech.farms.rack;

import net.minecraft.util.StringRepresentable;

/**
 * The lamp of a soil tray and of the rack's controller (mockup Z1): off with nothing to show, mint while running, grey
 * while idle, amber while the hub's output is full. A block state property, so the lamp costs nothing to draw and a
 * change is one block update.
 */
public enum PlotLamp implements StringRepresentable {
    /** No plant (tray) or no formed rack (controller). */
    OFF("off"),
    /** Growing. */
    RUN("run"),
    /** A plant that cannot grow now: no lab, no medium, wrong tier, no research. */
    IDLE("idle"),
    /** Output full: the plant waits grown. */
    FULL("full");

    private final String name;

    PlotLamp(String name) {
        this.name = name;
    }

    /** The lamp a plot in {@code status} shows. */
    public static PlotLamp of(PlotStatus status) {
        return switch (status) {
            case EMPTY -> OFF;
            case RUNNING, RUNNING_DRY -> RUN;
            case PAUSED -> FULL;
            default -> IDLE;
        };
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
