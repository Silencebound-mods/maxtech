package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import org.jspecify.annotations.Nullable;

/**
 * The highest danger class a lab cultures with the medium in its hub's tank (Farms PRD 5.4, 8: the medium tier sets the
 * allowed class): {@code danger.basicMaxClass}, {@code enrichedMaxClass} and {@code advancedMaxClass} (defaults II, IV
 * and V). Without a medium nothing runs. A specimen above the allowed class does not roll and pays nothing. Server
 * config; any thread.
 */
public final class ClassGate {
    private ClassGate() {
    }

    /** The highest class {@code tier} allows; null for no medium, which allows none. */
    public static @Nullable DangerClass maxClass(@Nullable MediumTier tier) {
        return tier == null ? null : DangerClass.ofLevel(FarmsServerConfig.mediumMaxClass(tier));
    }
}
