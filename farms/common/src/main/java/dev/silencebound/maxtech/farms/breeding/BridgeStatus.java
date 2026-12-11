package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import java.util.Locale;

/** Why the Gene Bridge waits, or that it runs; what its status line says. */
public enum BridgeStatus implements MenuStatus {
    /** No parent specimen block on two opposite faces. */
    NO_PARENTS(0, Tone.OFF),
    /** A cell in a soil rack or stall row without a plot of its rack on both sides along the row. */
    NEEDS_PLOTS(9, Tone.OFF),
    /** A parent holds no specimen. */
    EMPTY_PARENT(1, Tone.OFF),
    /** The parents hold specimens of different kinds or targets. */
    DIFFERENT_TARGETS(2, Tone.ERROR),
    /** Another bridge breeds from a parent now. */
    PARENT_BUSY(3, Tone.WARN),
    /** The output slot holds an offspring that has not been taken out. */
    OUTPUT_FULL(4, Tone.WARN),
    /** Not beside a lab with a hub. */
    NO_LAB(5, Tone.WARN),
    /** Less gel than one offspring needs. */
    NO_GEL(6, Tone.WARN),
    /** The hub has too little MU for the next step. */
    NO_POWER(7, Tone.WARN),
    /** The bridge owner's team has not researched the Gene Bridge. */
    NEEDS_RESEARCH(10, Tone.ERROR),
    /** Breeding. */
    RUNNING(8, Tone.OK);

    private final int id;
    private final String key;
    private final Tone tone;

    BridgeStatus(int id, Tone tone) {
        this.id = id;
        this.key = "gui.maxtech_farms.gene_bridge.status." + name().toLowerCase(Locale.ROOT);
        this.tone = tone;
    }

    /** The status's id on the wire; fixed per status. */
    public int id() {
        return id;
    }

    /** The status with {@code id}, or {@link #NO_PARENTS} for an unknown id. */
    public static BridgeStatus of(int id) {
        for (BridgeStatus status : values()) {
            if (status.id == id) {
                return status;
            }
        }
        return NO_PARENTS;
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
