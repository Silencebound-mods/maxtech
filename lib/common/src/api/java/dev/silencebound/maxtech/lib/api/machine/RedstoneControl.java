package dev.silencebound.maxtech.lib.api.machine;

import dev.silencebound.maxtech.lib.api.save.SaveInput;
import dev.silencebound.maxtech.lib.api.save.SaveOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A machine's {@link RedstoneMode} and the signal it last read, composed into the machine's block entity. Nothing
 * ticks: the block calls {@link #neighbourChanged} from its {@code neighborChanged}, the block entity calls
 * {@link #start} once in {@code onLoad}, and the machine's process asks {@link #allowsRun()} whether it may go on. The
 * signal is read the way vanilla's {@code hasNeighborSignal} reads it (a neighbour's weak signal, or a strong signal
 * into a conducting neighbour), except that a block in a chunk that is not loaded is never loaded: then the last
 * reading stays. Positions outside the build height give no signal.
 * <p>
 * <b>Pulse.</b> A host opts into {@link RedstoneMode#PULSE} by building the control with {@code pulses} true; without
 * it the control refuses that mode and loads it as {@link RedstoneMode#IGNORE}, and a menu should not offer it. A pulse
 * host gates every run it starts on {@link #tryStartRun()}, which in pulse mode uses one counted rising edge, and calls
 * {@link #runEnded()} when that run finishes or is dropped. Each rising edge counts one run; what happens to an edge
 * while a run goes on or another edge waits is the {@link PulseOverflow}: {@link PulseOverflow#DROP} (the default)
 * ignores it, {@link PulseOverflow#QUEUE} keeps it, up to {@link #MAX_QUEUED} waiting runs. A signal that stays on
 * counts nothing more, and an edge seen while the machine starts or loads is not counted. Waiting edges, the running
 * flag and the reading are saved with the mode, so an edge across a reload is neither lost nor counted twice. Changing
 * the mode drops the waiting edges. {@link MachineProcess} does all of this for its machine.
 * <p>
 * {@code changed} runs whenever something to save changed (pass the block entity's {@code setChanged}); {@code wake}
 * runs when {@link #allowsRun()} may have changed or an edge was counted, so a sleeping process can look again. Server
 * thread.
 */
public final class RedstoneControl {
    /** The most rising edges kept waiting for a run in {@link PulseOverflow#QUEUE}. */
    public static final int MAX_QUEUED = 64;

    private static final String MODE = "mode";
    private static final String POWERED = "powered";
    private static final String PULSES = "pulses";
    private static final String OVERFLOW = "overflow";
    private static final String RUNNING = "running";
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int UNPOWERED = 0;
    private static final int POWERED_READ = 1;
    private static final int UNKNOWN = -1;

    private final Runnable changed;
    private final Runnable wake;
    private final boolean pulses;
    private RedstoneMode mode = RedstoneMode.IGNORE;
    private PulseOverflow overflow = PulseOverflow.DROP;
    private boolean powered;
    private int pending;
    /** Whether a run started on a pulse and has not ended yet. */
    private boolean running;

    /**
     * A control without {@link RedstoneMode#PULSE}, for a machine that has no single run.
     *
     * @param changed
     *            marks the machine for saving
     * @param wake
     *            wakes the machine's process
     */
    public RedstoneControl(Runnable changed, Runnable wake) {
        this(changed, wake, false);
    }

    /**
     * @param changed
     *            marks the machine for saving
     * @param wake
     *            wakes the machine's process
     * @param pulses
     *            whether the machine offers {@link RedstoneMode#PULSE}; it must then start its runs through
     *            {@link #tryStartRun()} and end them with {@link #runEnded()}
     */
    public RedstoneControl(Runnable changed, Runnable wake, boolean pulses) {
        this.changed = changed;
        this.wake = wake;
        this.pulses = pulses;
    }

    /** Whether the machine offers {@link RedstoneMode#PULSE}. */
    public boolean offersPulse() {
        return pulses;
    }

    /** The mode; {@link RedstoneMode#IGNORE} until set. */
    public RedstoneMode mode() {
        return mode;
    }

    /** What pulse mode does with an edge during a run; {@link PulseOverflow#DROP} until set. */
    public PulseOverflow overflow() {
        return overflow;
    }

    /** Whether the machine got a signal at the last reading. */
    public boolean powered() {
        return powered;
    }

    /** The rising edges counted in {@link RedstoneMode#PULSE} and not used by a run yet. */
    public int pendingPulses() {
        return pending;
    }

    /** Whether a run started on a pulse has not ended yet. */
    public boolean pulseRunning() {
        return running;
    }

    /**
     * Whether the mode lets the machine run now: always, or with or without a signal by the mode; in
     * {@link RedstoneMode#PULSE} while an edge waits. In pulse mode a run that started keeps going; the process asks
     * this only before it starts one.
     */
    public boolean allowsRun() {
        return switch (mode) {
            case IGNORE -> true;
            case WITH_SIGNAL -> powered;
            case WITHOUT_SIGNAL -> !powered;
            case PULSE -> pending > 0;
        };
    }

    /**
     * The run gate: whether the machine may start a run now. In {@link RedstoneMode#PULSE} it uses one waiting edge for
     * the run and counts the run as going on until {@link #runEnded()}; in the other modes it is {@link #allowsRun()}
     * and changes nothing.
     */
    public boolean tryStartRun() {
        if (mode != RedstoneMode.PULSE) {
            return allowsRun();
        }
        if (pending == 0) {
            return false;
        }
        pending--;
        running = true;
        changed.run();
        return true;
    }

    /**
     * The run {@link #tryStartRun()} started finished or was dropped. Does nothing when no pulse run goes on, so a
     * process may call it for every run it ends.
     */
    public void runEnded() {
        if (!running) {
            return;
        }
        running = false;
        changed.run();
        if (pending > 0) {
            wake.run();
        }
    }

    /**
     * Sets the mode, drops waiting edges, saves and wakes; returns whether the mode changed. Refuses
     * {@link RedstoneMode#PULSE} on a control without it.
     */
    public boolean setMode(RedstoneMode next) {
        if (next == mode || (next == RedstoneMode.PULSE && !pulses)) {
            return false;
        }
        mode = next;
        pending = 0;
        running = false;
        changed.run();
        wake.run();
        return true;
    }

    /**
     * Sets what pulse mode does with an edge during a run and saves; switching to {@link PulseOverflow#DROP} drops the
     * queued edges beyond the next run. Returns whether it changed; refused on a control without pulse mode.
     */
    public boolean setOverflow(PulseOverflow next) {
        if (next == overflow || !pulses) {
            return false;
        }
        overflow = next;
        if (next == PulseOverflow.DROP) {
            pending = Math.min(pending, running ? 0 : 1);
        }
        changed.run();
        return true;
    }

    /**
     * Reads the signal at {@code pos} once as the machine starts (its {@code onLoad}), without counting an edge or
     * waking; the machine starts its process after.
     */
    public void start(Level level, BlockPos pos) {
        int read = read(level, pos);
        if (read != UNKNOWN && (read == POWERED_READ) != powered) {
            powered = read == POWERED_READ;
            changed.run();
        }
    }

    /**
     * A neighbour of the machine at {@code pos} changed: reads the signal, counts a rising edge in
     * {@link RedstoneMode#PULSE} by the {@link PulseOverflow}, and wakes the machine when that or the signal changes
     * whether it may run.
     */
    public void neighbourChanged(Level level, BlockPos pos) {
        int read = read(level, pos);
        boolean now = read == POWERED_READ || (read == UNKNOWN && powered);
        if (now == powered) {
            return;
        }
        boolean allowed = allowsRun();
        powered = now;
        boolean counted = now && mode == RedstoneMode.PULSE && count();
        changed.run();
        if (counted || allowed != allowsRun()) {
            wake.run();
        }
    }

    /** Counts one rising edge by the overflow; returns whether it counted. */
    private boolean count() {
        if (overflow == PulseOverflow.QUEUE) {
            if (pending >= MAX_QUEUED) {
                return false;
            }
        } else if (running || pending > 0) {
            return false;
        }
        pending++;
        return true;
    }

    /** Writes the mode, the overflow, the reading, the waiting edges and the running flag, leaving out defaults. */
    public void save(SaveOutput output) {
        if (mode != RedstoneMode.IGNORE) {
            output.putString(MODE, mode.serializedName());
        }
        if (overflow != PulseOverflow.DROP) {
            output.putString(OVERFLOW, overflow.serializedName());
        }
        if (powered) {
            output.putBoolean(POWERED, true);
        }
        if (pending > 0) {
            output.putInt(PULSES, pending);
        }
        if (running) {
            output.putBoolean(RUNNING, true);
        }
    }

    /**
     * Reads what {@link #save} wrote, without saving or waking. An unknown mode, and {@link RedstoneMode#PULSE} on a
     * control without it, load as {@link RedstoneMode#IGNORE}; the modes of Lib 0.58 and earlier load as
     * {@link RedstoneMode#byName} maps them. Waiting edges are cut to what the overflow keeps.
     */
    public void load(SaveInput input) {
        RedstoneMode loaded = RedstoneMode.byName(input.getStringOr(MODE, RedstoneMode.IGNORE.serializedName()));
        mode = loaded == RedstoneMode.PULSE && !pulses ? RedstoneMode.IGNORE : loaded;
        overflow = PulseOverflow.byName(input.getStringOr(OVERFLOW, PulseOverflow.DROP.serializedName()));
        powered = input.getBooleanOr(POWERED, false);
        boolean pulse = mode == RedstoneMode.PULSE;
        running = pulse && input.getBooleanOr(RUNNING, false);
        int most = overflow == PulseOverflow.QUEUE ? MAX_QUEUED : (running ? 0 : 1);
        pending = pulse ? Math.clamp(input.getIntOr(PULSES, 0), 0, most) : 0;
    }

    /**
     * Sets the mode, overflow and reading directly, like {@link #load} without a save tag: it neither saves nor wakes
     * and leaves no edge waiting or running. For migrating old data (a placed item's settings, a save from before the
     * control existed); a normal change goes through {@link #setMode} and {@link #setOverflow}.
     * {@link RedstoneMode#PULSE} on a control without it becomes {@link RedstoneMode#IGNORE}. Server thread.
     */
    public void restore(RedstoneMode mode, PulseOverflow overflow, boolean powered) {
        this.mode = mode == RedstoneMode.PULSE && !pulses ? RedstoneMode.IGNORE : mode;
        this.overflow = overflow;
        this.powered = powered;
        pending = 0;
        running = false;
    }

    /**
     * {@link #POWERED_READ}, {@link #UNPOWERED} or, when no loaded neighbour gives a signal but one is not loaded,
     * {@link #UNKNOWN}.
     */
    private static int read(Level level, BlockPos pos) {
        boolean unknown = false;
        for (Direction direction : DIRECTIONS) {
            BlockPos neighbour = pos.relative(direction);
            if (level.isOutsideBuildHeight(neighbour)) {
                continue;
            }
            if (!level.isLoaded(neighbour)) {
                unknown = true;
                continue;
            }
            BlockState state = level.getBlockState(neighbour);
            if (state.getSignal(level, neighbour, direction) > 0) {
                return POWERED_READ;
            }
            if (state.isRedstoneConductor(level, neighbour)) {
                for (Direction into : DIRECTIONS) {
                    BlockPos source = neighbour.relative(into);
                    if (level.isOutsideBuildHeight(source)) {
                        continue;
                    }
                    if (!level.isLoaded(source)) {
                        unknown = true;
                    } else if (level.getDirectSignal(source, into) > 0) {
                        return POWERED_READ;
                    }
                }
            }
        }
        return unknown ? UNKNOWN : UNPOWERED;
    }
}
