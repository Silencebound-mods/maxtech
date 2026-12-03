package dev.silencebound.maxtech.lib.api.showcase;

import org.jetbrains.annotations.ApiStatus;

/**
 * Builds a station on its pad. Lib has cleared the pad and laid its floor, sign and checklist post before it runs; the
 * script places its blocks through the pad's zone helpers ({@link StationPad#place}), its floor markers
 * ({@link StationPad#marker}) and item frames ({@link StationPad#itemFrame}). Server thread.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface StationBuild {
    /** Builds the station on {@code pad}. */
    void build(StationPad pad);
}
