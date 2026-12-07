package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import org.jspecify.annotations.Nullable;

/**
 * The medium line of the mineral vat's screen (FM4 mockup 5A): the tier the culture needs against the tier in the lab's
 * tank, "Medium: enriched, tank: basic", in the warn colour while the tank's is below. One constant per pair, as a
 * status line shows one lang key.
 */
public enum MineralVatMedium implements MenuStatus {
    NONE("none", Tone.OFF), BASIC_NONE("basic.none", Tone.WARN), BASIC_BASIC("basic.basic", Tone.OK), BASIC_ENRICHED(
            "basic.enriched", Tone.OK), BASIC_ADVANCED("basic.advanced", Tone.OK), ENRICHED_NONE("enriched.none",
                    Tone.WARN), ENRICHED_BASIC("enriched.basic", Tone.WARN), ENRICHED_ENRICHED("enriched.enriched",
                            Tone.OK), ENRICHED_ADVANCED("enriched.advanced", Tone.OK), ADVANCED_NONE("advanced.none",
                                    Tone.WARN), ADVANCED_BASIC("advanced.basic", Tone.WARN), ADVANCED_ENRICHED(
                                            "advanced.enriched",
                                            Tone.WARN), ADVANCED_ADVANCED("advanced.advanced", Tone.OK),
    /** A crystal seed: the crystal the tank's tier grows, or a warning while the tank is empty. */
    SEED_NONE("seed.none", Tone.WARN), SEED_BASIC("seed.basic", Tone.OK), SEED_ENRICHED("seed.enriched",
            Tone.OK), SEED_ADVANCED("seed.advanced", Tone.OK);

    private final String key;
    private final Tone tone;

    MineralVatMedium(String name, Tone tone) {
        this.key = "gui.maxtech_farms.mineral_vat.medium." + name;
        this.tone = tone;
    }

    /**
     * The line for {@code vat}: its culture's tier against its lab's tank, for a crystal seed the crystal the tank
     * grows; {@link #NONE} without a culture.
     */
    public static MineralVatMedium of(MineralVatBlockEntity vat) {
        var lab = vat.lab().orElse(null);
        var hub = lab == null ? null : lab.hub().orElse(null);
        MediumTier tank = hub == null || hub.storage().tank().amount() <= 0
                ? null
                : hub.storage().mediumTier().orElse(null);
        if (vat.isSeed()) {
            return switch (tankOrNone(tank)) {
                case 1 -> SEED_BASIC;
                case 2 -> SEED_ENRICHED;
                case 3 -> SEED_ADVANCED;
                default -> SEED_NONE;
            };
        }
        MineralCulture culture = vat.culture();
        if (culture == null) {
            return NONE;
        }
        return switch (culture.medium()) {
            case BASIC -> switch (tankOrNone(tank)) {
                case 1 -> BASIC_BASIC;
                case 2 -> BASIC_ENRICHED;
                case 3 -> BASIC_ADVANCED;
                default -> BASIC_NONE;
            };
            case ENRICHED -> switch (tankOrNone(tank)) {
                case 1 -> ENRICHED_BASIC;
                case 2 -> ENRICHED_ENRICHED;
                case 3 -> ENRICHED_ADVANCED;
                default -> ENRICHED_NONE;
            };
            case ADVANCED -> switch (tankOrNone(tank)) {
                case 1 -> ADVANCED_BASIC;
                case 2 -> ADVANCED_ENRICHED;
                case 3 -> ADVANCED_ADVANCED;
                default -> ADVANCED_NONE;
            };
        };
    }

    private static int tankOrNone(@Nullable MediumTier tank) {
        if (tank == null) {
            return 0;
        }
        return switch (tank) {
            case BASIC -> 1;
            case ENRICHED -> 2;
            case ADVANCED -> 3;
        };
    }

    @Override
    public String translationKey() {
        return key;
    }

    @Override
    public Tone tone() {
        return tone;
    }
}
