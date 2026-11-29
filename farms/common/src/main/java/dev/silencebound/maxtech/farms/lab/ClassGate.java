package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import org.jspecify.annotations.Nullable;

/**
 * The highest danger class a lab cultures with the medium in its hub's tank (Farms PRD 5.4, 8: the medium tier sets the
 * allowed class). A specimen above it does not roll and pays nothing. Until the medium tiers exist (FM2 item 3) every
 * medium allows every class. Pure; any thread.
 */
public final class ClassGate {
    private ClassGate() {
    }

    /** The highest class {@code medium} allows; {@code null} for a tank without a medium. */
    public static DangerClass maxClass(@Nullable FluidKey medium) {
        return DangerClass.V;
    }
}
