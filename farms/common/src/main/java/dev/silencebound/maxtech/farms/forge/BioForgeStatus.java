package dev.silencebound.maxtech.farms.forge;

import dev.silencebound.maxtech.lib.api.menu.MenuStatus;

/** What the bio-forge is doing, for its screen's status line. Every state but {@link #RUNNING} sleeps. */
public enum BioForgeStatus implements MenuStatus {
    /** The input slots are empty. */
    IDLE("idle", Tone.OFF),
    /** A smelt is in progress and biomass burns. */
    RUNNING("running", Tone.OK),
    /** The inputs match no recipe. */
    NO_RECIPE("no_recipe", Tone.WARN),
    /** A smelt needs fuel and the fuel slot holds no biomass; the smelt keeps its progress. */
    NO_FUEL("no_fuel", Tone.WARN),
    /** The result or byproduct slot has no room for the smelt's outputs. */
    OUTPUT_FULL("output_full", Tone.WARN),
    /** The redstone mode keeps the forge from running; a smelt keeps its progress. */
    REDSTONE_OFF("redstone_off", Tone.OFF);

    /** The prefix of every state's lang key. */
    public static final String KEY_PREFIX = "gui.maxtech_farms.bio_forge.status";

    private final String key;
    private final Tone tone;

    BioForgeStatus(String name, Tone tone) {
        this.key = KEY_PREFIX + "." + name;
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
