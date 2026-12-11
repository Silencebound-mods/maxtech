package dev.silencebound.maxtech.farms.lab;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import org.jspecify.annotations.Nullable;

/**
 * A specimen block a lab takes beside its tubes and rolls in its one batched pass ({@link LabRolls}): the gel vat and
 * the mineral vat. A single-block kind is its own block entity, which the tubes find by type. The lab keeps every kind
 * in one list in placement order, so {@code limits.maxVatsPerLab} counts all vat kinds together (the newest blocks show
 * the lab full, whatever their kind) and a lab short of nutrient or MU pays the due specimens in that order (owner,
 * 2026-12-07). What a kind rolls, what it costs and what gates it are its own: the pass only asks.
 * <p>
 * The pass methods take the pass's state ({@link LabPass}) and must not allocate on the way: they run for every
 * specimen of a lab once per pass. Server thread only.
 */
public interface LabSpecimen {
    /**
     * Whether this is a soil rack plot, which counts against {@code limits.maxPlotsPerLab} rather than
     * {@code limits.maxVatsPerLab}.
     */
    default boolean isPlot() {
        return false;
    }

    /** The limit group of gel and mineral vats: {@code limits.maxVatsPerLab}. */
    int VATS = 0;
    /** The limit group of soil rack plots: {@code limits.maxPlotsPerLab}. */
    int PLOTS = 1;
    /** The limit group of stalls: {@code limits.maxStallsPerLab}. */
    int STALLS = 2;

    /** Which server limit the block counts against: {@link #VATS}, {@link #PLOTS} or {@link #STALLS}. */
    default int limitGroup() {
        return isPlot() ? PLOTS : VATS;
    }

    /** The server limit of {@code group}, read now; 0 is no limit. */
    static int limitOf(int group) {
        return switch (group) {
            case PLOTS -> FarmsServerConfig.limitsMaxPlotsPerLab();
            case STALLS -> FarmsServerConfig.limitsMaxStallsPerLab();
            default -> FarmsServerConfig.limitsMaxVatsPerLab();
        };
    }

    /**
     * Adds this block, found beside a tube, to {@code out} for the lab's look at its tubes, with every block that joins
     * the lab through it (a mineral vat's cluster, FM7 item 6), each once. Called by the lab only, on tube and
     * neighbour events.
     */
    default void collectCluster(ObjectArrayList<LabSpecimen> out) {
        if (!out.contains(this)) {
            out.add(this);
        }
    }

    /** Whether the block still exists; a gone one is skipped until the lab's tubes look again. */
    boolean isAlive();

    /** Game time the block was first loaded, -1 before; orders the lab's specimens, saved with the block. */
    long placedAt();

    /** The block's position as a {@code BlockPos.asLong()} value; orders specimens placed in the same tick. */
    long anchorPos();

    /** Whether {@code network} may take the block: it belongs to no other live lab. */
    boolean isFreeFor(LabNetwork network);

    /** {@code network} found the block beside its tubes ({@code joined}) or no longer does. Called by the lab only. */
    void setLab(LabNetwork network, boolean joined);

    /**
     * Whether the block holds something the pass can roll now (a specimen it can make, research done, the block
     * complete); one that cannot waits for its own change, with no timer. Asked once per specimen and pass.
     */
    boolean readyToRoll(LabPass pass);

    /** Game time of the next roll, or -1 before the first cycle. */
    long nextRoll();

    /** Sets the next roll's game time (-1: no cycle yet); called by the lab's rolls and GameTests only. */
    void setNextRoll(long gameTime);

    /**
     * The cycle that just rolled ended; whether the block starts another at once. True unless the block runs on
     * redstone pulses and no pulse waits (a pulse run ends here and a waiting pulse starts the next). Called by the
     * pass only, once per rolled cycle, before it sets the next roll.
     */
    default boolean continueCycle() {
        return true;
    }

    /**
     * Decides whether the next cycle runs boosted from the hub tank's fill in percent and Auto's thresholds; called by
     * the pass only. Returns the decision.
     */
    boolean updateBoost(int fillPercent, int boostAbove, int normalBelow);

    /** Shows the block's state again; sends to clients only when what they see changed. */
    void refreshLook();

    /** The current cycle in ticks, at the current rate and with the pass's cycle floor. */
    int cycleTicks(LabPass pass);

    /**
     * Prices one cycle with {@link LabPass#quote}; returns false, quoting nothing, when the hub's medium does not allow
     * the specimen, which then pays nothing and does not roll.
     */
    boolean quote(LabPass pass);

    /**
     * The chance in {@link SuccessCurve#CERTAIN} parts that a paid cycle succeeds, or -1 when nothing can roll after
     * all (the specimen went away); a -1 cycle stays paid and draws no random number.
     */
    int successChance(LabPass pass);

    /**
     * A paid cycle succeeded: rolls its output into the pass ({@link LabPass#drop}) and credits its owner's research.
     * The output follows the specimen's Gain ({@link LabPass#gainRolls}) and Lucky ({@link LabPass#lucky}).
     */
    void succeed(LabPass pass);

    /** The specimen's traits as a mask of {@link dev.silencebound.maxtech.farms.specimen.SpecimenTrait#bit()}s. */
    int traits();

    /** What the block remembers for Frugal and Hardy, saved with it. */
    TraitRuns traitRuns();

    /**
     * The medium tier a Hardy specimen in this block runs dry at when the hub's tank is empty, or null for a specimen
     * that is not Hardy or a block that never ran on medium (it waits).
     */
    default @Nullable MediumTier hardyMedium() {
        return (traits() & SpecimenTrait.HARDY.bit()) != 0 ? traitRuns().lastMedium() : null;
    }
}
