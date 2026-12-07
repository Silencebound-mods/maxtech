package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.lib.api.menu.MenuStatus;

/**
 * The rate line of the gel vat's screen: "Boosting" while the cycles run boosted, or why the vat runs Normal although
 * it is set to Boost or Auto (the owner's team has not researched the rate); otherwise nothing, not even the dot.
 */
public enum VatRateNote implements MenuStatus {
    NONE("", Tone.OFF), BOOSTING("boosting", Tone.OK), BOOST_LOCKED("boost_locked",
            Tone.ERROR), AUTO_LOCKED("auto_locked", Tone.ERROR);

    private final String key;
    private final Tone tone;

    VatRateNote(String name, Tone tone) {
        this.key = name.isEmpty() ? "" : "gui.maxtech_farms.gel_vat.rate_note." + name;
        this.tone = tone;
    }

    /** The line of {@code vat}. */
    public static VatRateNote of(GelVat vat) {
        if (vat.isRateLocked()) {
            return vat.setRate() == RateMode.AUTO ? AUTO_LOCKED : BOOST_LOCKED;
        }
        return VatMenu.boosted(vat) ? BOOSTING : NONE;
    }

    /**
     * The line of a specimen block set to {@code set}, which runs Normal for lack of research when {@code locked}, and
     * whose screen shows boosted numbers when {@code boosted}.
     */
    public static VatRateNote of(RateMode set, boolean locked, boolean boosted) {
        if (locked) {
            return set == RateMode.AUTO ? AUTO_LOCKED : BOOST_LOCKED;
        }
        return boosted ? BOOSTING : NONE;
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
