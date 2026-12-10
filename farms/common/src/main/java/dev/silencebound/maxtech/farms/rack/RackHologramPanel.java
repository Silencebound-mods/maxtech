package dev.silencebound.maxtech.farms.rack;

import net.minecraft.nbt.CompoundTag;

/**
 * What a rack kind's hologram needs of its panel, so one renderer and one {@link RackLook} serve the soil rack
 * ({@link RackPanel}) and the stall row ({@code StallPanel}). Immutable once made; the server makes a new one when
 * something may have changed and sends it only if it differs ({@code equals}). Any thread.
 */
public interface RackHologramPanel {
    /** Whether the rack formed. */
    boolean formed();

    /** The plots: positions, cycles and phases. */
    RackPlots plots();

    /** The marker of plot {@code index}. */
    RackPanel.Marker marker(int index);

    /** Writes the panel into {@code tag}. */
    void write(CompoundTag tag);
}
