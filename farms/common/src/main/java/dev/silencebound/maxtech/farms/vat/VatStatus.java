package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.ClassGate;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;

/** The status line of the gel vat's screen: the first state that applies, in declaration order. */
public enum VatStatus implements MenuStatus {
    /** Another controller reaches the vat's cages: neither vat works until one is gone. */
    TWO_CONTROLLERS("two_controllers", Tone.ERROR),
    /** The controller is not at the lower centre of the side it faces out of: the vat does not form. */
    CONTROLLER_PLACE("controller_place", Tone.WARN),
    /** No specimen, or one whose mob cannot be made. */
    EMPTY("empty", Tone.OFF),
    /** The mob is over {@code vat.maxSize} and the vat holds no shrink card. */
    NEEDS_SHRINK("needs_shrink", Tone.WARN),
    /** The cage is not a filled box of the size the specimen needs ({@link GelVat#need}). */
    WRONG_SIZE("wrong_size", Tone.WARN),
    /** Not joined to a lab with a hub. */
    NO_LAB("no_lab", Tone.WARN),
    /** The lab already has the server's most vats ({@code limits.maxVatsPerLab}); this one does not roll. */
    LAB_FULL("lab_full", Tone.ERROR),
    /** The redstone mode keeps the vat from running (the signal at its controller). */
    REDSTONE_OFF("redstone_off", Tone.OFF),
    /** The team of the vat's owner has not researched the specimen's danger class; the vat waits for it. */
    NEEDS_RESEARCH("needs_research", Tone.ERROR),
    /** The hub's tank holds no medium. */
    NO_MEDIUM("no_medium", Tone.WARN),
    /** The hub's medium does not allow the specimen's danger class. */
    CLASS_TOO_HIGH("class_too_high", Tone.ERROR),
    /** A Gene Bridge breeds from the vat: it pauses until the offspring is made. */
    BREEDING("breeding", Tone.WARN),
    /** The hub's output is full: the lab rolls nothing until something is taken out. */
    PAUSED("paused", Tone.WARN),
    /** None of the above. */
    RUNNING("running", Tone.OK),
    /** A Hardy specimen that ran on medium before keeps running on MU alone while the hub's tank is empty. */
    RUNNING_DRY("running_dry", Tone.OK);

    private final String key;
    private final Tone tone;

    VatStatus(String name, Tone tone) {
        this.key = "gui.maxtech_farms.gel_vat.status." + name;
        this.tone = tone;
    }

    /** The state {@code vat} is in. Server thread. */
    public static VatStatus of(GelVat vat) {
        if (!vat.hasOneController()) {
            return TWO_CONTROLLERS;
        }
        if (!vat.isControllerPlaced()) {
            return CONTROLLER_PLACE;
        }
        DangerClass danger = vat.dangerClass();
        if (danger == null) {
            return EMPTY;
        }
        if (vat.isOversized()) {
            return NEEDS_SHRINK;
        }
        if (!vat.fits()) {
            return WRONG_SIZE;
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
        if (vat.isClassLocked()) {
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
        DangerClass allowed = ClassGate.maxClass(medium);
        if (allowed == null) {
            return NO_MEDIUM;
        }
        if (danger.isAbove(allowed)) {
            return CLASS_TOO_HIGH;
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
