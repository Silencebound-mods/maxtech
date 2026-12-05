package dev.silencebound.maxtech.farms.bench;

import java.util.Locale;

/**
 * What the experiment bench's status line says: why Start is refused, that it may start, or how a run goes. Synced to
 * the screen by its {@link #id}. Immutable; any thread.
 */
public enum BenchStatus {
    /** No cell selected. */
    PICK(0, Tone.IDLE),
    /** Research is off: nothing to run, a run waits. */
    RESEARCH_OFF(1, Tone.BAD),
    /** Nobody placed the bench, so no team gets the result. */
    NO_OWNER(2, Tone.BAD),
    /** The selected cell needs other cells first, or is no bench cell (any more). */
    NOT_AVAILABLE(3, Tone.BAD),
    /** The owner's team has the cell already. */
    COMPLETE(4, Tone.GOOD),
    /** The input slots lack something the cell uses. */
    MISSING_INPUTS(5, Tone.WARN),
    /** The cell needs a specimen and the slot is empty. */
    NO_SPECIMEN(6, Tone.WARN),
    /** The specimen is of too low a class or generation. */
    WRONG_SPECIMEN(7, Tone.WARN),
    /** Start may be pressed. */
    READY(8, Tone.GOOD),
    /** A run goes on. */
    RUNNING(9, Tone.GOOD),
    /** A run waits: no lab hub beside the bench's tubes. */
    NO_LAB(10, Tone.WARN),
    /** A run waits for MU in the hub. */
    NO_POWER(11, Tone.WARN),
    /** A run waits for medium in the hub's tank. */
    NO_MEDIUM(12, Tone.WARN),
    /** A finished run waits: the owner's team lost a cell the run's cell needs. */
    WAITING(13, Tone.WARN),
    /** Start may go, but only a member of the owner's team may press it. */
    NOT_MEMBER(14, Tone.WARN),
    /** A run ended without its cell: the team had it already; what Start took is back in the slots. */
    ENDED_COMPLETE(15, Tone.WARN),
    /** A run ended without its cell: the cell changed or is gone; what Start took is back in the slots. */
    ENDED_CHANGED(16, Tone.WARN);

    /** How the line is coloured. */
    public enum Tone {
        IDLE, GOOD, WARN, BAD
    }

    private final int id;
    private final Tone tone;

    BenchStatus(int id, Tone tone) {
        this.id = id;
        this.tone = tone;
    }

    /** The synced id; stable, new values take new ids. */
    public int id() {
        return id;
    }

    /** The line's colour. */
    public Tone tone() {
        return tone;
    }

    /** The lang key of the line. */
    public String translationKey() {
        return "gui.maxtech_farms.experiment_bench.status." + name().toLowerCase(Locale.ROOT);
    }

    /** The status of id {@code id}, or {@link #PICK} for an unknown one (a synced value from another version). */
    public static BenchStatus of(int id) {
        for (BenchStatus status : values()) {
            if (status.id == id) {
                return status;
            }
        }
        return PICK;
    }
}
