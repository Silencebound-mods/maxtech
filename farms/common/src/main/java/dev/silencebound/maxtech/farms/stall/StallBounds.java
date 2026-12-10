package dev.silencebound.maxtech.farms.stall;

import java.util.Set;
import net.minecraft.world.entity.EntityType;

/**
 * Which animals are measured by their body alone for the fit and the centring (owner 2026-12-11): the mooshroom's
 * mushrooms, a render layer, may touch the roof panel, so it is fitted like a cow. A narrow exception, not a way to
 * loosen the fit of other animals. Immutable; any thread.
 */
public final class StallBounds {
    private static final Set<EntityType<?>> BODY_ONLY = Set.of(EntityType.MOOSHROOM);

    private StallBounds() {
    }

    /** Whether {@code type} is measured by its body alone, its render layers left out of the bounds. */
    public static boolean ignoreLayers(EntityType<?> type) {
        return BODY_ONLY.contains(type);
    }
}
