package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;

/**
 * The tank line of the mineral vat's screen, under the medium line: what the lab's tank holds, in the warn colour while
 * the culture needs a better tier. The medium line and this one share the 240 px menu where one "needs x (tank: y)"
 * line was cut off.
 */
public enum MineralVatTank implements MenuStatus {
    /** Not joined to a hub. */
    NO_HUB("no_hub", Tone.OFF),
    /** The tank holds no medium. */
    EMPTY("empty", Tone.WARN), BASIC("basic", Tone.OK), ENRICHED("enriched", Tone.OK), ADVANCED("advanced", Tone.OK),
    /** A tier below what the culture needs. */
    BASIC_LOW("basic_low", Tone.WARN), ENRICHED_LOW("enriched_low", Tone.WARN);

    private final String key;
    private final Tone tone;

    MineralVatTank(String name, Tone tone) {
        this.key = "gui.maxtech_farms.mineral_vat.tank." + name;
        this.tone = tone;
    }

    /** The line for {@code vat}. Server thread. */
    public static MineralVatTank of(MineralVatBlockEntity vat) {
        var lab = vat.lab().orElse(null);
        var hub = lab == null ? null : lab.hub().orElse(null);
        if (hub == null) {
            return NO_HUB;
        }
        MediumTier tank = hub.storage().tank().amount() <= 0 ? null : hub.storage().mediumTier().orElse(null);
        if (tank == null) {
            return EMPTY;
        }
        MineralCulture culture = vat.isSeed() ? null : vat.culture();
        MediumTier needed = culture == null ? MediumTier.BASIC : culture.medium();
        return switch (tank) {
            case BASIC -> needed == MediumTier.BASIC ? BASIC : BASIC_LOW;
            case ENRICHED -> needed == MediumTier.ADVANCED ? ENRICHED_LOW : ENRICHED;
            case ADVANCED -> ADVANCED;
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
