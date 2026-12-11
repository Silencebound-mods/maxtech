package dev.silencebound.maxtech.farms.booster;

import dev.silencebound.maxtech.lib.api.menu.MenuStatus;

/**
 * The booster line of a specimen block's screen (P2): what the catalyst in its slot unlocks. Nothing without a
 * catalyst; "Catalyst: killer drops at N %" while it opens drops in the specimen's loot; a warning while the specimen's
 * loot has none it could open (crops, minerals, most animals).
 */
public enum BoosterNote implements MenuStatus {
    NONE("", Tone.OFF), OPENS("opens", Tone.OK), NOTHING("nothing", Tone.WARN);

    /** Lang key prefix of the lines; the rack screens add {@code opens} and {@code nothing} themselves. */
    public static final String KEY = "gui.maxtech_farms.booster.";
    /** Lang key of the line with the chance; args: the chance in percent. */
    public static final String CHANCE_KEY = KEY + "chance";
    /** Lang key of the booster slots' label. */
    public static final String SLOTS_KEY = KEY + "slots";

    private final String key;
    private final Tone tone;

    BoosterNote(String name, Tone tone) {
        this.key = name.isEmpty() ? "" : KEY + name;
        this.tone = tone;
    }

    /** The line for a catalyst of {@code tier} (0 for none) over loot it {@code opens} something in. */
    public static BoosterNote of(int tier, boolean opens) {
        if (tier <= 0) {
            return NONE;
        }
        return opens ? OPENS : NOTHING;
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
