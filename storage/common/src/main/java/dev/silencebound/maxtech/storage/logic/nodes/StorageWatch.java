package dev.silencebound.maxtech.storage.logic.nodes;

import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicWatchKind;

/**
 * What Storage's logic nodes watch on a network ({@link StorageNodes}): the Logic Controller subscribes to each such
 * watch of its rules and offers a new value when the network tells it one changed, or passes an event on. Registered
 * with Lib's logic api while Storage is constructed.
 * <p>
 * Do not rename the constants: a controller saves the values it last read from other networks under keys that hold the
 * constant's name ({@code LogicWorker.remoteValueKey}), so a renamed kind loses them.
 * {@code StorageWatchSavedNamesTest} pins the names.
 */
public enum StorageWatch implements LogicWatchKind {
    /** The count of the watch's item in the network, or in the devices labelled with its label. */
    ITEM_COUNT("item_count", false),
    /** Whether the network has power: 1 or 0. */
    POWER("power", false),
    /** A crafting job for the watch's item (any job when empty) finished. A signal. */
    JOB_FINISHED("job_finished", true),
    /** The value the watch's name names of the sensor labelled with its label. */
    SENSOR("sensor", false),
    /** Whether the devices labelled with the watch's label are switched on: 1 or 0. */
    DEVICE("device", false),
    /**
     * The busiest link on the route of the labelled devices (or the controller's) to the network's controller, in
     * percent of its channels in use (M7L area E).
     */
    LOAD("load", false),
    /** How many devices of the network carry the watch's label (M7L area E). */
    DEVICE_COUNT("device_count", false),
    /** How many drive cells have no byte free, in the labelled drives or the whole network. */
    FULL("full", false),
    /**
     * FE stored in the network's store, or in the labelled devices (energy cells and controllers). The controller looks
     * at most once per {@code condition.minIntervalTicks}, since it can change every tick.
     */
    ENERGY("energy", false),
    /** The FE capacity that goes with {@link #ENERGY}. */
    ENERGY_CAPACITY("energy_capacity", false),
    /**
     * Bytes used in the network's cells, or in the cells of the labelled drives. Looked at, like {@link #ENERGY}, at
     * most once per {@code condition.minIntervalTicks} after the contents changed.
     */
    BYTES_USED("bytes_used", false),
    /** The byte capacity that goes with {@link #BYTES_USED}. */
    BYTES_TOTAL("bytes_total", false),
    /**
     * The network's unfinished crafting jobs for the watch's item (any item when empty), packed by {@link #packCraft}:
     * how many wait for a CPU, and whether one runs.
     */
    CRAFT_JOBS("craft_jobs", false),
    /**
     * The network's crafting CPUs that are free to take a job, and of them the ones automation may take (not kept free
     * for players, M7L2 chunk 20), packed by {@link #packCpus}.
     */
    CRAFT_CPUS("craft_cpus", false),
    /**
     * Items of the watch's item (any item when empty; a tag matches each item in it) went into or out of the network
     * through a device labelled with its label (any device, or a player, when empty); its number is the direction: 0
     * both, 1 into the network, 2 out of it. A signal with an amount: the items moved since the last run.
     */
    ITEM_MOVES("item_moves", true),
    /**
     * A crafting job for the watch's item (any job when empty) stopped with something missing. A signal with an amount
     * (how many of the first missing item were short) and that item.
     */
    CRAFT_FAILED("craft_failed", true),
    /**
     * A player opened a terminal of the network labelled with the watch's label (any terminal when empty). A signal.
     */
    TERMINAL_OPENED("terminal_opened", true),
    /**
     * The labelled stock keepers: their first rule for the watch's item (a tag matches each item in it; every rule when
     * empty). The number picks the value: {@link #STOCK_KEEP}, {@link #STOCK_RESTART}, {@link #STOCK_BATCH} or
     * {@link #STOCK_FLAGS}. Read from the keepers' own state, which tells the controller when it changes.
     */
    STOCK("stock", false),
    /**
     * The labelled machine pool (M7L2 row 17): its members and how many of them are idle, packed by
     * {@code Pools#packStatus}. A member is idle while the sensor value the watch's name names meets the condition its
     * number packs ({@code Pools#packIdle}); with no value named every member is.
     */
    POOL("pool", false),
    /** A member of the labelled machine pool turned idle, as for {@link #POOL}. A signal with how many did. */
    POOL_IDLE("pool_idle", true),
    /** The network's load shedding level (M7L2 row 21): 0 (none) to 4. */
    SHED_LEVEL("shed_level", false),
    /**
     * A task on a task board (M7C item 15), named by the watch's name (scope, board and task as
     * {@code TaskNames.logicName} writes them): its goal's progress shifted left by one, with bit 0 set while it is
     * done.
     */
    TASK("task", false),
    /**
     * How many alarms of the network's controller are active, of the kind the watch's number names
     * ({@code AlarmKind.id() + 1}, 0 for any kind).
     */
    ALARMS("alarms", false),
    /**
     * A player with access pressed a hologram button (a projector in the Button style) labelled with the watch's label
     * (any button when empty). A signal.
     */
    HOLOGRAM_CLICKED("hologram_clicked", true),
    /**
     * Players (not spectators) within the "Player near" range of a hologram projector labelled with the watch's label,
     * each counted once. Looked at on {@code logic.playerCheckTicks}, as Player nearby, while a rule watches it.
     */
    HOLOGRAM_PLAYERS("hologram_players", false);

    /** {@link #STOCK} value: the rule's keep amount. */
    public static final long STOCK_KEEP = 0;
    /** {@link #STOCK} value: the rule's restart threshold. */
    public static final long STOCK_RESTART = 1;
    /** {@link #STOCK} value: the rule's batch size, 0 for no limit. */
    public static final long STOCK_BATCH = 2;
    /** {@link #STOCK} value: the state bits below. */
    public static final long STOCK_FLAGS = 3;
    /** {@link #STOCK_FLAGS} bit: a labelled keeper has a rule for the item. */
    public static final long STOCK_FOUND = 1;
    /** {@link #STOCK_FLAGS} bit: the first matching rule is switched on. */
    public static final long STOCK_ON = 2;
    /** {@link #STOCK_FLAGS} bit: a matching rule has a background job out. */
    public static final long STOCK_RUNNING = 4;
    /** {@link #STOCK_FLAGS} bit: a matching rule is filling (fell below its restart threshold, not full yet). */
    public static final long STOCK_FILLING = 8;
    /** {@link #STOCK_FLAGS} bit: a matching rule cannot be satisfied now (refused or ended with something missing). */
    public static final long STOCK_SHORT = 16;

    private final String id;
    private final boolean signal;

    StorageWatch(String path, boolean signal) {
        this.id = "maxtech_storage:" + path;
        this.signal = signal;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public boolean signal() {
        return signal;
    }

    /** Registers every kind with Lib's logic registry; during Storage's construction. */
    static void registerAll() {
        for (StorageWatch kind : values()) {
            LogicRegistry.register(kind);
        }
    }

    /** A {@link #CRAFT_JOBS} value: {@code waiting} jobs (at most {@link Integer#MAX_VALUE}) and whether one runs. */
    public static long packCraft(long waiting, boolean running) {
        return Math.clamp(waiting, 0L, (long) Integer.MAX_VALUE) * 2 + (running ? 1 : 0);
    }

    /** A {@link #CRAFT_CPUS} value: the free CPUs in the low 32 bits, those automation may take above them. */
    public static long packCpus(int free, int forAutomation) {
        return ((long) Math.max(0, forAutomation) << 32) | Math.max(0, free);
    }
}
