package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;

/** The status line of the mineral vat's screen: the first state that applies, in declaration order. */
public enum MineralVatStatus implements MenuStatus {
    /** No mineral specimen. */
    EMPTY("empty", Tone.OFF),
    /** A mineral no datapack has a culture table for, or a crystal seed with no table for the tank's tier. */
    NO_CULTURE("no_culture", Tone.ERROR),
    /** Not joined to a lab with a hub. */
    NO_LAB("no_lab", Tone.WARN),
    /** The lab already has the server's most specimen blocks ({@code limits.maxVatsPerLab}). */
    LAB_FULL("lab_full", Tone.ERROR),
    /** The redstone mode keeps the vat from running. */
    REDSTONE_OFF("redstone_off", Tone.OFF),
    /** The team of the vat's owner has not researched growing this mineral. */
    NEEDS_RESEARCH("needs_research", Tone.ERROR),
    /** The hub's tank holds no medium. */
    NO_MEDIUM("no_medium", Tone.WARN),
    /** The culture needs enriched medium or better; the vat idles. */
    NEEDS_ENRICHED("needs_enriched", Tone.WARN),
    /** The culture needs advanced medium; the vat idles. */
    NEEDS_ADVANCED("needs_advanced", Tone.WARN),
    /** A Gene Bridge breeds from the vat: it pauses until the offspring is made. */
    BREEDING("breeding", Tone.WARN),
    /** The hub's output is full: the lab rolls nothing until something is taken out. */
    PAUSED("paused", Tone.WARN),
    /** None of the above. */
    RUNNING("running", Tone.OK),
    /** A Hardy specimen that ran on medium before keeps culturing on MU alone while the hub's tank is empty. */
    RUNNING_DRY("running_dry", Tone.OK);

    private final String key;
    private final Tone tone;

    MineralVatStatus(String name, Tone tone) {
        this.key = "gui.maxtech_farms.mineral_vat.status." + name;
        this.tone = tone;
    }

    /** The state {@code vat} is in. Server thread. */
    public static MineralVatStatus of(MineralVatBlockEntity vat) {
        if (vat.mineral().isEmpty()) {
            return EMPTY;
        }
        if (!vat.hasCulture()) {
            return NO_CULTURE;
        }
        LabNetwork lab = vat.lab().orElse(null);
        LabHubBlockEntity hub = lab == null ? null : lab.hub().orElse(null);
        if (lab == null || hub == null) {
            return NO_LAB;
        }
        if (lab.isOverVatLimit(vat)) {
            return LAB_FULL;
        }
        if (!vat.redstone().allowsRun() && !vat.redstone().pulseRunning()) {
            return REDSTONE_OFF;
        }
        if (vat.isMineralLocked()) {
            return NEEDS_RESEARCH;
        }
        MediumTier medium = hub.storage().mediumTier().orElse(null);
        boolean dry = false;
        if (medium == null || hub.storage().tank().amount() <= 0) {
            medium = vat.hardyMedium();
            if (medium == null) {
                return NO_MEDIUM;
            }
            dry = true;
        }
        MineralCulture culture = vat.culture(medium);
        if (culture == null) {
            // A crystal seed in a tier no datapack has a crystal table for.
            return NO_CULTURE;
        }
        if (!MineralVatBlockEntity.grows(culture, medium)) {
            return culture.medium() == MediumTier.ADVANCED ? NEEDS_ADVANCED : NEEDS_ENRICHED;
        }
        if (vat.bridgeHold().held()) {
            return BREEDING;
        }
        return lab.rolls().isPaused() ? PAUSED : dry ? RUNNING_DRY : RUNNING;
    }

    /** Whether the vat is cycling: {@link #RUNNING} or {@link #RUNNING_DRY}. */
    public boolean isRunning() {
        return this == RUNNING || this == RUNNING_DRY;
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
