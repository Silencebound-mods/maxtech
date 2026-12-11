package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
import dev.silencebound.maxtech.farms.rack.RackStatus;
import java.util.Locale;
import net.minecraft.world.entity.EntityType;

/** The status line of one stall: the first state that applies, in declaration order. */
public enum StallStatus implements RackStatus {
    /** No animal specimen. */
    EMPTY(Tone.OFF),
    /** The stall is in no formed stall row: no controller, or the row breaks a forming rule. */
    NO_ROW(Tone.WARN),
    /** The specimen names an animal this game does not have. */
    UNKNOWN_ANIMAL(Tone.ERROR),
    /** The animal's model does not fit this stall: it needs the big stall. */
    NEEDS_BIG_STALL(Tone.ERROR),
    /** The animal's model fits no stall. */
    TOO_BIG(Tone.ERROR),
    /** The row is not joined to a lab with a hub. */
    NO_LAB(Tone.WARN),
    /** The lab already has the server's most stalls ({@code limits.maxStallsPerLab}). */
    LAB_FULL(Tone.ERROR),
    /** The team of the row's owner has not researched keeping animals of this medium tier. */
    NEEDS_RESEARCH(Tone.ERROR),
    /** The hub's tank holds no medium. */
    NO_MEDIUM(Tone.WARN),
    /** A Nether animal in basic medium: the stall idles. */
    NEEDS_ENRICHED(Tone.WARN),
    /** An End animal below advanced medium: the stall idles. */
    NEEDS_ADVANCED(Tone.WARN),
    /** The row's output tanks are full: its stalls roll nothing until fluid is taken out. */
    TANK_FULL(Tone.WARN),
    /** A Gene Bridge cell breeds from the stall: it pauses until the offspring is made. */
    BREEDING(Tone.WARN),
    /** The hub's output is full: the lab rolls nothing until something is taken out. */
    PAUSED(Tone.WARN),
    /** None of the above. */
    RUNNING(Tone.OK),
    /** A Hardy specimen that ran on medium before keeps running on MU alone while the hub's tank is empty. */
    RUNNING_DRY(Tone.OK);

    private final String key = "gui.maxtech_farms.stall.status." + name().toLowerCase(Locale.ROOT);
    private final Tone tone;

    StallStatus(Tone tone) {
        this.tone = tone;
    }

    /** The state {@code stall} is in. Server thread. */
    public static StallStatus of(StallBlockEntity stall) {
        if (!stall.hasPlant()) {
            return EMPTY;
        }
        StallRowControllerBlockEntity row = stall.rack();
        if (row == null) {
            return NO_ROW;
        }
        EntityType<?> animal = stall.animalType();
        if (animal == null) {
            return UNKNOWN_ANIMAL;
        }
        if (!stall.size().accepts(animal)) {
            return animal.is(StallContent.NO_STALL_ANIMALS) ? TOO_BIG : NEEDS_BIG_STALL;
        }
        LabNetwork lab = stall.lab().orElse(null);
        LabHubBlockEntity hub = lab == null ? null : lab.hubOrNull();
        if (lab == null || hub == null) {
            return NO_LAB;
        }
        if (lab.isOverVatLimit(stall)) {
            return LAB_FULL;
        }
        MediumTier needs = stall.tier();
        if (row.isMediumLocked(needs)) {
            return NEEDS_RESEARCH;
        }
        MediumTier medium = hub.storage().mediumTier().orElse(null);
        boolean dry = false;
        if (medium == null || hub.storage().tank().amount() <= 0) {
            medium = stall.hardyMedium();
            if (medium == null) {
                return NO_MEDIUM;
            }
            dry = true;
        }
        if (medium.compareTo(needs) < 0) {
            return needs == MediumTier.ADVANCED ? NEEDS_ADVANCED : NEEDS_ENRICHED;
        }
        if (row.isTankBlocked()) {
            return TANK_FULL;
        }
        if (stall.bridgeHold().held()) {
            return BREEDING;
        }
        return lab.rolls().isPaused() ? PAUSED : dry ? RUNNING_DRY : RUNNING;
    }

    /** The lamp a stall in this state shows. */
    public PlotLamp lamp() {
        return switch (this) {
            case EMPTY -> PlotLamp.OFF;
            case RUNNING, RUNNING_DRY -> PlotLamp.RUN;
            case PAUSED, TANK_FULL -> PlotLamp.FULL;
            default -> PlotLamp.IDLE;
        };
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
