package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.vat.RateMode;
import org.jspecify.annotations.Nullable;

/**
 * One plot's state for the rack screen, packed in an int ({@link RackSync}): bits 0 to 3 the {@link PlotStatus}, bits 4
 * to 8 the zone id ({@link RackZones#NONE} for none), bit 9 set when the tray has its own specimen, bits 10 and 11 the
 * plot's own rate (0 for none, else the {@link RateMode} after it), bit 12 set while it runs boosted. Pure arithmetic;
 * any thread.
 */
public final class PlotState {
    private static final int STATUS_MASK = 0xF;
    private static final int ZONE_SHIFT = 4;
    private static final int ZONE_MASK = 0x1F;
    private static final int OWN_SPECIMEN = 1 << 9;
    private static final int RATE_SHIFT = 10;
    private static final int RATE_MASK = 0x3;
    private static final int BOOSTING = 1 << 12;
    private static final PlotStatus[] STATUSES = PlotStatus.values();
    private static final RateMode[] RATES = RateMode.values();

    private PlotState() {
    }

    /** Packs one plot's state. */
    public static int pack(RackStatus status, int zone, boolean ownSpecimen, @Nullable RateMode ownRate,
            boolean boosting) {
        return pack(status.ordinal(), zone, ownSpecimen, ownRate, boosting);
    }

    /** Packs one plot's state from its status's ordinal. */
    @SuppressWarnings("EnumOrdinal") // the ordinal only travels to a client of the same build
    public static int pack(int status, int zone, boolean ownSpecimen, @Nullable RateMode ownRate, boolean boosting) {
        return (status & STATUS_MASK) | (zone & ZONE_MASK) << ZONE_SHIFT | (ownSpecimen ? OWN_SPECIMEN : 0)
                | (ownRate == null ? 0 : ownRate.ordinal() + 1) << RATE_SHIFT | (boosting ? BOOSTING : 0);
    }

    /** The state of {@code tray} in {@code rack} now. Server thread. */
    static int of(SoilRackControllerBlockEntity rack, SoilTrayBlockEntity tray) {
        return of(rack, tray, PlotStatus.of(tray));
    }

    /** The state of {@code plot} in {@code rack} now, in {@code status}. Server thread. */
    public static int of(RackController<?> rack, RackPlot<?> plot, RackStatus status) {
        long offset = rack.offsetOf(plot.getBlockPos());
        return pack(status, rack.zones().zoneOf(offset), !plot.specimen().isEmpty(), rack.zones().rateOverride(offset),
                plot.isBoosting());
    }

    /** The plot's status as its enum's ordinal; the client looks it up in the kind's values. */
    public static int statusIndex(int state) {
        return state & STATUS_MASK;
    }

    /** The plot's soil status; {@link PlotStatus#EMPTY} for a value out of range. */
    public static PlotStatus status(int state) {
        int ordinal = state & STATUS_MASK;
        return ordinal < STATUSES.length ? STATUSES[ordinal] : PlotStatus.EMPTY;
    }

    /** The plot's zone id, {@link RackZones#NONE} for none. */
    public static int zone(int state) {
        return state >>> ZONE_SHIFT & ZONE_MASK;
    }

    /** Whether the tray has its own specimen (an exception to its zone). */
    public static boolean ownSpecimen(int state) {
        return (state & OWN_SPECIMEN) != 0;
    }

    /** The plot's own rate, null for none. */
    public static @Nullable RateMode ownRate(int state) {
        int value = state >>> RATE_SHIFT & RATE_MASK;
        return value == 0 || value > RATES.length ? null : RATES[value - 1];
    }

    /** Whether the plot is an exception to its zone: its own specimen or its own rate. */
    public static boolean isException(int state) {
        return ownSpecimen(state) || ownRate(state) != null;
    }

    /** Whether the plot runs boosted. */
    public static boolean boosting(int state) {
        return (state & BOOSTING) != 0;
    }
}
