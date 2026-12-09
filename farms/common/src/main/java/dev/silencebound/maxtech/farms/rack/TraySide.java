package dev.silencebound.maxtech.farms.rack;

import net.minecraft.util.StringRepresentable;

/**
 * One horizontal side of a soil tray in its look (a block state property, set from the neighbours by
 * {@link RackParts#side}).
 */
public enum TraySide implements StringRepresentable {
    /** Nothing of the rack beside it: the rim stands. */
    OPEN("open"),
    /** A tray or the controller right beside it: the rim opens, so a bed reads as one bed. */
    JOINED("joined"),
    /**
     * An aisle beside it with a tray of the same layer beyond, and a layer above: the rim stands and the frame's beam
     * runs over the aisle cell next to it, at the height of the next layer.
     */
    BEAM("beam");

    private final String name;

    TraySide(String name) {
        this.name = name;
    }

    /** Whether the rim stands on this side. */
    public boolean rim() {
        return this != JOINED;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
