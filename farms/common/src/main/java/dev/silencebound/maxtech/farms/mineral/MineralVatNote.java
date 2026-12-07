package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.vat.VatRateNote;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;

/**
 * The line under the mineral vat's status: the Minerals cell a locked mineral still needs (the status line is too
 * narrow to name it), else the rate note of the gel vat's screen. Always has text, because a status line draws its dot
 * even when the text is empty; the gel vat's empty rate note showed as a stray grey square.
 */
public enum MineralVatNote implements MenuStatus {
    /** Nothing to say: the vat runs at the normal rate. */
    NORMAL("normal", Tone.OFF), BOOSTING("boosting", Tone.OK), BOOST_LOCKED("boost_locked",
            Tone.ERROR), AUTO_LOCKED("auto_locked", Tone.ERROR),
    /** Nether minerals wait for the Minerals tab's Containment II cell. */
    CELL_ENRICHED("cell_enriched", Tone.ERROR),
    /** End minerals wait for the Minerals tab's Containment III cell. */
    CELL_ADVANCED("cell_advanced", Tone.ERROR);

    private final String key;
    private final Tone tone;

    MineralVatNote(String name, Tone tone) {
        this.key = "gui.maxtech_farms.mineral_vat.note." + name;
        this.tone = tone;
    }

    /** The line for {@code vat}. Server thread. */
    public static MineralVatNote of(MineralVatBlockEntity vat) {
        if (vat.isMineralLocked()) {
            MineralCulture culture = vat.culture();
            return culture != null && culture.medium() == MediumTier.ADVANCED ? CELL_ADVANCED : CELL_ENRICHED;
        }
        return switch (VatRateNote.of(vat.setRate(), vat.isRateLocked(), vat.showsBoosted())) {
            case NONE -> NORMAL;
            case BOOSTING -> BOOSTING;
            case BOOST_LOCKED -> BOOST_LOCKED;
            case AUTO_LOCKED -> AUTO_LOCKED;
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
