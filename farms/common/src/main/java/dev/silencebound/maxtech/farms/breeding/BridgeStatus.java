package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import java.util.Locale;

/** Why the Gene Bridge waits, or that it runs; what its status line says. */
public enum BridgeStatus implements MenuStatus {
    /** No parent specimen block on two opposite faces. */
    NO_PARENTS(Tone.OFF),
    /** A cell in a soil rack or stall row without a plot of its rack on both sides along the row. */
    NEEDS_PLOTS(Tone.OFF),
    /** A parent holds no specimen. */
    EMPTY_PARENT(Tone.OFF),
    /** The parents hold specimens of different kinds or targets. */
    DIFFERENT_TARGETS(Tone.ERROR),
    /** Another bridge breeds from a parent now. */
    PARENT_BUSY(Tone.WARN),
    /** The output slot holds an offspring that has not been taken out. */
    OUTPUT_FULL(Tone.WARN),
    /** Not beside a lab with a hub. */
    NO_LAB(Tone.WARN),
    /** Less gel than one offspring needs. */
    NO_GEL(Tone.WARN),
    /** The hub has too little MU for the next step. */
    NO_POWER(Tone.WARN),
    /** Breeding. */
    RUNNING(Tone.OK);

    private final String key;
    private final Tone tone;

    BridgeStatus(Tone tone) {
        this.key = "gui.maxtech_farms.gene_bridge.status." + name().toLowerCase(Locale.ROOT);
        this.tone = tone;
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
