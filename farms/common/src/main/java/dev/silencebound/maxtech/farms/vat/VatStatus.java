package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.ClassGate;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;

/** The status line of the gel vat's screen: the first state that applies, in declaration order. */
public enum VatStatus implements MenuStatus {
    /** No specimen, or one whose mob cannot be made. */
    EMPTY("empty", Tone.OFF),
    /** Not joined to a lab with a hub. */
    NO_LAB("no_lab", Tone.WARN),
    /** The lab already has the server's most vats ({@code limits.maxVatsPerLab}); this one does not roll. */
    LAB_FULL("lab_full", Tone.ERROR),
    /** The team of the vat's owner has not researched the specimen's danger class; the vat waits for it. */
    NEEDS_RESEARCH("needs_research", Tone.ERROR),
    /** The hub's tank holds no medium. */
    NO_MEDIUM("no_medium", Tone.WARN),
    /** The hub's medium does not allow the specimen's danger class. */
    CLASS_TOO_HIGH("class_too_high", Tone.ERROR),
    /** The hub's output is full: the lab rolls nothing until something is taken out. */
    PAUSED("paused", Tone.WARN),
    /** None of the above. */
    RUNNING("running", Tone.OK);

    private final String key;
    private final Tone tone;

    VatStatus(String name, Tone tone) {
        this.key = "gui.maxtech_farms.gel_vat.status." + name;
        this.tone = tone;
    }

    /** The state {@code vat} is in. Server thread. */
    public static VatStatus of(GelVatBlockEntity vat) {
        DangerClass danger = vat.dangerClass();
        if (danger == null) {
            return EMPTY;
        }
        LabNetwork lab = vat.lab().orElse(null);
        LabHubBlockEntity hub = lab == null ? null : lab.hub().orElse(null);
        if (lab == null || hub == null) {
            return NO_LAB;
        }
        if (lab.isOverVatLimit(vat)) {
            return LAB_FULL;
        }
        if (vat.isClassLocked()) {
            return NEEDS_RESEARCH;
        }
        DangerClass allowed = ClassGate.maxClass(hub.storage().mediumTier().orElse(null));
        if (allowed == null || hub.storage().tank().amount() <= 0) {
            return NO_MEDIUM;
        }
        if (danger.isAbove(allowed)) {
            return CLASS_TOO_HIGH;
        }
        return lab.rolls().isPaused() ? PAUSED : RUNNING;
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
