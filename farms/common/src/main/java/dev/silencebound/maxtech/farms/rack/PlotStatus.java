package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.harvest.Harvest;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import java.util.Locale;
import net.minecraft.server.level.ServerLevel;

/** The status line of one soil rack plot: the first state that applies, in declaration order. */
public enum PlotStatus implements RackStatus {
    /** No crop or sapling specimen. */
    EMPTY(Tone.OFF),
    /** The tray is in no formed rack: no controller, or the rack breaks a forming rule. */
    NO_RACK(Tone.WARN),
    /** Nothing is known about what the plant yields ({@link Harvest#line()} says why). */
    UNSUPPORTED(Tone.ERROR),
    /** The rack is not joined to a lab with a hub. */
    NO_LAB(Tone.WARN),
    /** The lab already has the server's most soil rack plots ({@code limits.maxPlotsPerLab}). */
    LAB_FULL(Tone.ERROR),
    /** The team of the rack's owner has not researched growing plants of this medium tier. */
    NEEDS_RESEARCH(Tone.ERROR),
    /** The hub's tank holds no medium. */
    NO_MEDIUM(Tone.WARN),
    /** A Nether plant in basic medium: the plot idles. */
    NEEDS_ENRICHED(Tone.WARN),
    /** An End plant below advanced medium: the plot idles. */
    NEEDS_ADVANCED(Tone.WARN),
    /** A Gene Bridge cell breeds from the tray: it pauses until the offspring is made. */
    BREEDING(Tone.WARN),
    /** The hub's output is full: the lab rolls nothing until something is taken out. */
    PAUSED(Tone.WARN),
    /** None of the above. */
    RUNNING(Tone.OK),
    /** A Hardy specimen that ran on medium before keeps running on MU alone while the hub's tank is empty. */
    RUNNING_DRY(Tone.OK);

    private final String key = "gui.maxtech_farms.soil_tray.status." + name().toLowerCase(Locale.ROOT);
    private final Tone tone;

    PlotStatus(Tone tone) {
        this.tone = tone;
    }

    /** The state {@code tray} is in. Server thread. */
    public static PlotStatus of(SoilTrayBlockEntity tray) {
        if (!tray.hasPlant()) {
            return EMPTY;
        }
        SoilRackControllerBlockEntity rack = tray.rack();
        if (rack == null || !(tray.getLevel() instanceof ServerLevel level)) {
            return NO_RACK;
        }
        Harvest harvest = tray.harvest(level);
        if (harvest == null || !harvest.supported()) {
            return UNSUPPORTED;
        }
        LabNetwork lab = tray.lab().orElse(null);
        LabHubBlockEntity hub = lab == null ? null : lab.hubOrNull();
        if (lab == null || hub == null) {
            return NO_LAB;
        }
        if (lab.isOverVatLimit(tray)) {
            return LAB_FULL;
        }
        MediumTier needs = tray.tier();
        if (rack.isMediumLocked(needs)) {
            return NEEDS_RESEARCH;
        }
        MediumTier medium = hub.storage().mediumTier().orElse(null);
        boolean dry = false;
        if (medium == null || hub.storage().tank().amount() <= 0) {
            medium = tray.hardyMedium();
            if (medium == null) {
                return NO_MEDIUM;
            }
            dry = true;
        }
        if (medium.compareTo(needs) < 0) {
            return needs == MediumTier.ADVANCED ? NEEDS_ADVANCED : NEEDS_ENRICHED;
        }
        if (tray.bridgeHold().held()) {
            return BREEDING;
        }
        return lab.rolls().isPaused() ? PAUSED : dry ? RUNNING_DRY : RUNNING;
    }

    @Override
    public boolean isRunning() {
        return this == RUNNING || this == RUNNING_DRY;
    }

    @Override
    public boolean isEmpty() {
        return this == EMPTY;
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
