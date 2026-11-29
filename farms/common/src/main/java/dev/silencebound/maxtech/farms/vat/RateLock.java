package dev.silencebound.maxtech.farms.vat;

import org.jspecify.annotations.Nullable;

/**
 * The pack option that fixes every gel vat's rate ({@code rates.lockedMode}, Farms PRD 15.8): {@link #OFF} leaves the
 * rate switch on the vat's screen; any other value runs every vat at that rate and hides the switch.
 */
public enum RateLock {
    OFF, NORMAL, BOOST, AUTO;

    /** The rate every vat runs at, or null when players choose. */
    public @Nullable RateMode mode() {
        return switch (this) {
            case OFF -> null;
            case NORMAL -> RateMode.NORMAL;
            case BOOST -> RateMode.BOOST;
            case AUTO -> RateMode.AUTO;
        };
    }
}
