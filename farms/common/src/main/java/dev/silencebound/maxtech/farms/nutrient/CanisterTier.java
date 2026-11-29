package dev.silencebound.maxtech.farms.nutrient;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;

/** The three canister sizes; each one's capacity in mB is a config value. */
public enum CanisterTier {
    SMALL("canister_small"), MEDIUM("canister_medium"), LARGE("canister_large");

    private final String id;

    CanisterTier(String id) {
        this.id = id;
    }

    /** The item's registry path. */
    public String id() {
        return id;
    }

    /** How much medium a canister of this size holds, in mB. */
    public int capacityMb() {
        return switch (this) {
            case SMALL -> FarmsServerConfig.canisterSmallMb();
            case MEDIUM -> FarmsServerConfig.canisterMediumMb();
            case LARGE -> FarmsServerConfig.canisterLargeMb();
        };
    }
}
