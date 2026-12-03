package dev.silencebound.maxtech.storage.logic.nodes;

import static dev.silencebound.maxtech.lib.logic.NodeTypes.AMOUNT;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.ANY_ITEM;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.DEVICE_LABEL;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.FLUID;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.IN_ITEM;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.IN_LABEL;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.ITEM_NAME;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.ITEM_SETTING;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.LABEL_NAME;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.MODE;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.NETWORK_LABEL;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.SWITCH_BACK;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.SWITCH_BACK_SETTING;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.TAG;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.THRESHOLD;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.THRESHOLD_SETTING;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.VALUE;
import static dev.silencebound.maxtech.lib.logic.PortType.EVENT;
import static dev.silencebound.maxtech.lib.logic.PortType.ITEM;
import static dev.silencebound.maxtech.lib.logic.PortType.NUMBER;
import static dev.silencebound.maxtech.lib.logic.PortType.YES_NO;

import dev.silencebound.maxtech.lib.api.logic.LogicWatch;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.api.logic.NodeSettingsView;
import dev.silencebound.maxtech.lib.logic.CardEdits;
import dev.silencebound.maxtech.lib.logic.Checks;
import dev.silencebound.maxtech.lib.logic.CrossingBehaviour;
import dev.silencebound.maxtech.lib.logic.CompiledGraph;
import dev.silencebound.maxtech.lib.logic.LogicEvaluator;
import dev.silencebound.maxtech.lib.logic.LogicLang;
import dev.silencebound.maxtech.lib.logic.NodeCategory;
import dev.silencebound.maxtech.lib.logic.NodeHints;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.SettingSpec;
import dev.silencebound.maxtech.storage.display.task.TaskNames;
import java.util.List;
import java.util.Optional;

/**
 * Storage's own logic nodes: the reads and events of a storage network (item counts, sensors, devices, crafting, stock
 * keepers, machine pools, load shedding, task boards). Each is a behaviour registered through Lib's logic api under its
 * bare id, which saved rules name, with the watches the Logic Controller subscribes to ({@link StorageWatch}). Lib's
 * engine runs them like any other mod's nodes; ids, ports, settings, memory and lang keys are those the rules were
 * saved with.
 */
public final class StorageNodes {
    /** The crafting-job-failed node's item output (M7L2): the job's first missing item, in the run it failed. */
    public static final String MISSING_ITEM = "missing_item";
    /** A task node's outputs (M7C item 15). */
    public static final String DONE = "done";
    public static final String PROGRESS = "progress";
    /** The item moves node's direction setting. */
    public static final String DIRECTION = "direction";

    // Yes/no outputs a rule card says as checks of their own, with their subject (moved here from the core's cards).
    private static final String CHECK_DEVICE_ON = LogicLang.add("card.check.device_on", "%s is on");
    private static final String CHECK_DEVICE_OFF = LogicLang.add("card.check.device_off", "%s is off");
    private static final String CHECK_CRAFTING = LogicLang.add("card.check.crafting", "%s is being crafted");
    // Stock status yes/no outputs (M7L2 row 15); the arguments are the item and the keeper's label.
    private static final String CHECK_STOCK_BELOW = LogicLang.add("card.check.stock_below",
            "%s in %s is below its restart amount");
    private static final String CHECK_STOCK_CRAFTING = LogicLang.add("card.check.stock_crafting",
            "stock keeper %2$s is crafting %1$s");
    private static final String CHECK_STOCK_ON = LogicLang.add("card.check.stock_on",
            "the stock rule for %s in %s is on");
    // Pool status (M7L2 row 17): "any idle" as a check of its own; the argument is the pool's label.
    private static final String CHECK_POOL_IDLE = LogicLang.add("card.check.pool_idle", "a member of %s is idle");

    private static final long MAX = SettingSpec.MAX_NUMBER;
    private static final SettingSpec CROSS_MODE = SettingSpec.choice(MODE, "Mode", "above", "Above", "below", "Below");
    private static final SettingSpec SENSOR_VALUE_NAME = SettingSpec.text(VALUE, true, "Value");

    static {
        // The kinds go in before the types that watch them.
        StorageWatch.registerAll();
    }

    /** The alarm node's kind setting. */
    static final String ALARM_KIND = "alarm_kind";

    // Events
    public static final NodeType COUNT_CROSSES = register("count_crosses", "Item count crosses", NodeCategory.EVENTS,
            List.of(IN_ITEM, IN_LABEL),
            List.of(Port.output("crossed", EVENT, "Crossed"), Port.output("past", YES_NO, "Past the limit"),
                    Port.output("count", NUMBER, "Count")),
            List.of(ITEM_SETTING, NETWORK_LABEL, CROSS_MODE, THRESHOLD_SETTING, SWITCH_BACK_SETTING), 1, true,
            List.of(LogicWatch.of(StorageWatch.ITEM_COUNT).item(ITEM_NAME).label(LABEL_NAME)),
            new CrossingBehaviour(true), NodeHints.NONE.reachingNetworks());
    public static final NodeType POWER_CHANGES = register("power_changes", "Power changes", NodeCategory.EVENTS,
            List.of(), List.of(Port.output("changed", EVENT, "Changed"), Port.output("powered", YES_NO, "Powered")),
            List.of(), 1, false, List.of(LogicWatch.of(StorageWatch.POWER)), StorageNodes::powerChanges,
            NodeHints.NONE);
    public static final NodeType JOB_FINISHED = register("job_finished", "Crafting job finished", NodeCategory.EVENTS,
            List.of(IN_ITEM), List.of(Port.output("finished", EVENT, "Finished")), List.of(ANY_ITEM), 0, false,
            List.of(LogicWatch.of(StorageWatch.JOB_FINISHED).item(ITEM_NAME)), context -> event(context, 0),
            NodeHints.NONE);
    public static final NodeType SENSOR_CROSSES = register("sensor_crosses", "Sensor value crosses",
            NodeCategory.EVENTS, List.of(IN_LABEL),
            List.of(Port.output("crossed", EVENT, "Crossed"), Port.output("past", YES_NO, "Past the limit"),
                    Port.output(VALUE, NUMBER, "Value")),
            List.of(DEVICE_LABEL, SENSOR_VALUE_NAME, CROSS_MODE, THRESHOLD_SETTING, SWITCH_BACK_SETTING), 1, true,
            List.of(LogicWatch.of(StorageWatch.SENSOR).label(LABEL_NAME).name(StorageNodes::sensorValue)),
            new CrossingBehaviour(true), NodeHints.NONE.reachingNetworks());
    /**
     * The busiest link on the route of the labelled devices (or the controller) crosses a load in percent, with a
     * switch-back value, like the condition switch's link load. Load falls with time and no event says so: while over
     * the limit the controller looks again every {@code condition.minIntervalTicks}.
     */
    public static final NodeType LINK_OVERLOADED = register("link_overloaded", "Link overloaded", NodeCategory.EVENTS,
            List.of(IN_LABEL),
            List.of(Port.output("overloaded", EVENT, "Overloaded"), Port.output("over", YES_NO, "Over the limit"),
                    Port.output("load", NUMBER, "Load")),
            List.of(NETWORK_LABEL, SettingSpec.number(THRESHOLD, 0, 100, 90, "Limit"),
                    SettingSpec.number(SWITCH_BACK, 0, 100, 90, "Switch back at")),
            1, false, List.of(LogicWatch.of(StorageWatch.LOAD).label(LABEL_NAME)), new CrossingBehaviour(false),
            NodeHints.NONE);
    /** A device with the label joined or left the network, or got or lost the label. */
    public static final NodeType LABEL_DEVICES = register("label_devices", "Labelled device added or removed",
            NodeCategory.EVENTS, List.of(IN_LABEL),
            List.of(Port.output("added", EVENT, "Added"), Port.output("removed", EVENT, "Removed"),
                    Port.output("devices", NUMBER, "Devices")),
            List.of(DEVICE_LABEL), 1, false, List.of(LogicWatch.of(StorageWatch.DEVICE_COUNT).label(LABEL_NAME)),
            StorageNodes::devicesChange, NodeHints.NONE.reachingNetworks());
    /** A drive cell (in the labelled drives, or anywhere on the network) turned full. */
    public static final NodeType STORAGE_FULL = register("storage_full", "Drive or cell full", NodeCategory.EVENTS,
            List.of(IN_LABEL),
            List.of(Port.output("filled", EVENT, "A cell filled"), Port.output("any_full", YES_NO, "Any cell full"),
                    Port.output("full_cells", NUMBER, "Full cells")),
            List.of(NETWORK_LABEL), 1, false, List.of(LogicWatch.of(StorageWatch.FULL).label(LABEL_NAME)),
            StorageNodes::cellsFull, NodeHints.NONE.reachingNetworks());

    /**
     * Fires when the first of an item (or of a tag's items) comes into the network or the labelled storage (its count
     * leaves 0) and when the last one goes (its count reaches 0). The first look fires nothing; memory keeps a loaded
     * graph from firing for what was already there.
     */
    public static final NodeType ITEM_ARRIVES = register("item_arrives", "Item arrives or leaves", NodeCategory.EVENTS,
            List.of(IN_ITEM, IN_LABEL),
            List.of(Port.output("arrived", EVENT, "Arrived"), Port.output("gone", EVENT, "Left"),
                    Port.output("present", YES_NO, "Present"), Port.output("count", NUMBER, "Count")),
            List.of(ITEM_SETTING, NETWORK_LABEL), 1, false,
            List.of(LogicWatch.of(StorageWatch.ITEM_COUNT).item(ITEM_NAME).label(LABEL_NAME)), new Presence(),
            NodeHints.NONE.reachingNetworks());
    /**
     * Fires when an alarm of the network's controller (of one kind, or any) is raised and when one clears. The first
     * look fires nothing.
     */
    public static final NodeType ALARM_CHANGES = register("alarm_changes", "Alarm raised or cleared",
            NodeCategory.EVENTS, List.of(),
            List.of(Port.output("raised", EVENT, "Raised"), Port.output("cleared", EVENT, "Cleared"),
                    Port.output("active", YES_NO, "Any active"), Port.output("alarms", NUMBER, "Active alarms")),
            List.of(SettingSpec.choice(ALARM_KIND, "Alarm", "any_alarm", "Any alarm", "low_power", "Low power",
                    "storage_full", "Storage full", "craft_stuck", "Crafting stuck", "rule_error", "Rule paused",
                    "offline", "Drives offline")),
            1, false, List.of(LogicWatch.of(StorageWatch.ALARMS).number(StorageNodes::alarmKind)),
            StorageNodes::alarmChanges, NodeHints.NONE);

    // Read
    public static final NodeType ITEM_COUNT = register("item_count", "Item count", NodeCategory.READ,
            List.of(IN_ITEM, IN_LABEL), List.of(Port.output("count", NUMBER, "Count")),
            List.of(ITEM_SETTING, NETWORK_LABEL), 0, true,
            List.of(LogicWatch.of(StorageWatch.ITEM_COUNT).item(ITEM_NAME).label(LABEL_NAME)),
            context -> context.setNumber(0, context.watched(0)),
            NodeHints.NONE.reachingNetworks().takingRuntimeItem().fittingBranches()
                    .withEachSentence(settings -> Optional.of(LogicLang.PREFIX + "node.item_count."
                            + (unlabelled(settings) ? "each_network" : "each") + "_sentence"))
                    .withMissingSentence(settings -> Optional.of(LogicLang.PREFIX + "node.item_count.missing"
                            + (unlabelled(settings) ? "_network" : "") + "_sentence")));
    public static final NodeType SENSOR_VALUE = register("sensor_value", "Sensor value", NodeCategory.READ,
            List.of(IN_LABEL), List.of(Port.output(VALUE, NUMBER, "Value")), List.of(DEVICE_LABEL, SENSOR_VALUE_NAME),
            0, false, List.of(LogicWatch.of(StorageWatch.SENSOR).label(LABEL_NAME).name(StorageNodes::sensorValue)),
            context -> context.setNumber(0, context.watched(0)), NodeHints.NONE.reachingNetworks());
    public static final NodeType DEVICE_STATE = register("device_state", "Device state", NodeCategory.READ,
            List.of(IN_LABEL), List.of(Port.output("on", YES_NO, "On")), List.of(DEVICE_LABEL), 0, false,
            List.of(LogicWatch.of(StorageWatch.DEVICE).label(LABEL_NAME)),
            context -> context.setYes(0, context.watched(0) != 0), NodeHints.NONE.reachingNetworks().withCheckPhrase(
                    "on", new NodeHints.Phrase(CHECK_DEVICE_ON, CHECK_DEVICE_OFF, List.of(LABEL_NAME))));
    /**
     * Millibuckets of a fluid, or of every fluid in a fluid tag, on the network or in the labelled storage: the item
     * count's read, through the same watch.
     */
    public static final NodeType FLUID_AMOUNT = register("fluid_amount", "Fluid amount", NodeCategory.READ,
            List.of(Port.optional(FLUID, ITEM, "Fluid"), IN_LABEL),
            List.of(Port.output("amount_mb", NUMBER, "Amount (mB)")),
            List.of(SettingSpec.fluid(FLUID, true, "Fluid"), NETWORK_LABEL), 0, false,
            List.of(LogicWatch.of(StorageWatch.ITEM_COUNT).item(FLUID).label(LABEL_NAME)),
            context -> context.setNumber(0, context.watched(0)), NodeHints.NONE.reachingNetworks());
    /**
     * MU stored in the network's store, or in the labelled energy cells and controllers, with the capacity and how full
     * it is in percent. Looked at most once per {@code condition.minIntervalTicks}, since it can change every tick.
     */
    public static final NodeType ENERGY = register("energy", "Energy", NodeCategory.READ, List.of(IN_LABEL),
            List.of(Port.output("stored", NUMBER, "Stored MU"), Port.output("capacity", NUMBER, "Capacity MU"),
                    Port.output("percent", NUMBER, "Percent full")),
            List.of(NETWORK_LABEL), 0, false,
            List.of(LogicWatch.of(StorageWatch.ENERGY).label(LABEL_NAME),
                    LogicWatch.of(StorageWatch.ENERGY_CAPACITY).label(LABEL_NAME)),
            StorageNodes::energy, NodeHints.NONE.reachingNetworks());
    /**
     * Free and total bytes of the network's storage cells, or of the cells in the labelled drives, and how full they
     * are in percent. Bulk drives and storage chests count items, not bytes, and are left out.
     */
    public static final NodeType FREE_SPACE = register("free_space", "Free storage", NodeCategory.READ,
            List.of(IN_LABEL), List.of(Port.output("free_bytes", NUMBER, "Free bytes"),
                    Port.output("total_bytes", NUMBER, "Total bytes"), Port.output("percent", NUMBER, "Percent full")),
            List.of(NETWORK_LABEL), 0, false,
            List.of(LogicWatch.of(StorageWatch.BYTES_USED).label(LABEL_NAME),
                    LogicWatch.of(StorageWatch.BYTES_TOTAL).label(LABEL_NAME)),
            StorageNodes::freeSpace, NodeHints.NONE.reachingNetworks());
    /**
     * Whether a crafting job for the item (any item when empty) runs on a CPU, how many wait for one, how many CPUs
     * could take a job of the network now, and how many of those an automated job may take (M7L2 chunk 20).
     */
    public static final NodeType CRAFT_STATUS = register("craft_status", "Crafting status", NodeCategory.READ,
            List.of(IN_ITEM),
            List.of(Port.output("running", YES_NO, "Running"), Port.output("waiting", NUMBER, "Waiting jobs"),
                    Port.output("free_cpus", NUMBER, "Free CPUs"),
                    Port.output("auto_cpus", NUMBER, "Free CPUs for automation")),
            List.of(ANY_ITEM), 0, false,
            List.of(LogicWatch.of(StorageWatch.CRAFT_JOBS).item(ITEM_NAME), LogicWatch.of(StorageWatch.CRAFT_CPUS)),
            StorageNodes::craftStatus,
            NodeHints.NONE.withCheckPhrase("running", new NodeHints.Phrase(CHECK_CRAFTING, "", List.of(ITEM_NAME))));
    /** How many items of an item tag the network (or the labelled storage) holds: the item count's read for tags. */
    public static final NodeType COUNT_BY_TAG = register("count_by_tag", "Count by tag", NodeCategory.READ,
            List.of(Port.optional(TAG, ITEM, "Tag"), IN_LABEL), List.of(Port.output("count", NUMBER, "Count")),
            List.of(SettingSpec.tag(TAG, true, "Tag"), NETWORK_LABEL), 0, false,
            List.of(LogicWatch.of(StorageWatch.ITEM_COUNT).item(TAG).label(LABEL_NAME)),
            context -> context.setNumber(0, context.watched(0)), NodeHints.NONE.reachingNetworks());

    // Hooks
    /**
     * Fires when items of an item or tag (any item when empty) go into or out of the network through a labelled device
     * (any device, or a player at a terminal, when the label is empty): once per committed transfer, with the amount.
     */
    public static final NodeType ITEM_MOVES = register("item_moves", "Items move in or out", NodeCategory.EVENTS,
            List.of(IN_ITEM, IN_LABEL),
            List.of(Port.output("moved", EVENT, "Moved"), Port.output(AMOUNT, NUMBER, "Amount")),
            List.of(ANY_ITEM, NETWORK_LABEL,
                    SettingSpec.choice(DIRECTION, "Direction", "both", "In or out", "into", "Into the network",
                            "out_of", "Out of the network")),
            0, false,
            List.of(LogicWatch.of(StorageWatch.ITEM_MOVES).item(ITEM_NAME).label(LABEL_NAME)
                    .number(settings -> choice(settings.text(DIRECTION), "both", "into", "out_of"))),
            context -> amountEvent(context, 0, 1), NodeHints.NONE);
    /**
     * Fires when a crafting job for the item, or any item of the tag (any job when empty), stops with something
     * missing. "Missing" is how many of the first missing item were short, and "missing item" is that item: wired into
     * the item input of a node that takes it while it runs, that node takes it in the run the job failed, and a
     * notice's {@code {item}} names it. The why line lists every missing item.
     */
    public static final NodeType CRAFT_FAILED = register("craft_failed", "Crafting job failed", NodeCategory.EVENTS,
            List.of(IN_ITEM),
            List.of(Port.output("failed", EVENT, "Failed"), Port.output("missing", NUMBER, "Missing amount"),
                    Port.output(MISSING_ITEM, ITEM, "Missing item")),
            List.of(ANY_ITEM), 0, false, List.of(LogicWatch.of(StorageWatch.CRAFT_FAILED).item(ITEM_NAME)),
            StorageNodes::craftFailed, NodeHints.NONE);
    /** Fires when a player opens a terminal of the network with the label (any terminal when empty). */
    public static final NodeType PLAYER_USES_TERMINAL = register("player_uses_terminal", "Player opens a terminal",
            NodeCategory.EVENTS, List.of(IN_LABEL), List.of(Port.output("opened", EVENT, "Opened")),
            List.of(NETWORK_LABEL), 0, false, List.of(LogicWatch.of(StorageWatch.TERMINAL_OPENED).label(LABEL_NAME)),
            context -> event(context, 0), NodeHints.NONE);
    /**
     * A task on a task board (M7C item 15), by board and task name, the team's board or the network's: whether it is
     * done, and its goal's progress. The board's screens and every other change tell the controller.
     */
    public static final NodeType TASK_STATE = register("task_state", "Task", NodeCategory.READ, List.of(),
            List.of(Port.output(DONE, YES_NO, "Done"), Port.output(PROGRESS, NUMBER, "Progress")),
            List.of(SettingSpec.text(TaskNames.BOARD, false, "Board"), SettingSpec.text(TaskNames.TASK, true, "Task"),
                    TaskNames.scopeSetting()),
            0, false, List.of(LogicWatch.of(StorageWatch.TASK).name(StorageNodes::taskName)), StorageNodes::task,
            NodeHints.NONE);

    // Stock keepers (M7L2 row 15)
    /**
     * A labelled stock keeper's rule for an item: its keep amount, restart threshold and batch, the item's count in the
     * network, whether the count is below where the rule starts filling, whether a background job for it is out and
     * whether the rule is switched on. Read from the keeper's own state, which tells the controller when it changes.
     */
    public static final NodeType STOCK_STATUS = register("stock_status", "Stock rule status", NodeCategory.READ,
            List.of(IN_ITEM, IN_LABEL), List.of(Port.output("keep", NUMBER, "Keep"),
                    Port.output("restart", NUMBER, "Restart below"), Port.output("batch", NUMBER, "Batch"),
                    Port.output("count", NUMBER, "Count"), Port.output("below", YES_NO, "Below restart"),
                    Port.output("crafting", YES_NO, "Job out"), Port.output("on", YES_NO, "On")),
            List.of(ITEM_SETTING, DEVICE_LABEL), 0, false,
            List.of(stock(StorageWatch.STOCK_KEEP), stock(StorageWatch.STOCK_RESTART), stock(StorageWatch.STOCK_BATCH),
                    stock(StorageWatch.STOCK_FLAGS), LogicWatch.of(StorageWatch.ITEM_COUNT).item(ITEM_NAME)),
            StorageNodes::stockStatus,
            NodeHints.NONE.fittingBranches()
                    .withEachSentence(settings -> Optional.of(LogicLang.PREFIX + "node.stock_status.each_sentence"))
                    .withCheckPhrase("below", stockPhrase(CHECK_STOCK_BELOW))
                    .withCheckPhrase("crafting", stockPhrase(CHECK_STOCK_CRAFTING))
                    .withCheckPhrase("on", stockPhrase(CHECK_STOCK_ON)));
    /**
     * Fires when a labelled stock keeper's rule for the item (any rule when empty) cannot be satisfied: its request was
     * refused or its job ended with something missing. Once per change, and "recovered" once it can again.
     */
    public static final NodeType STOCK_SHORT = register("stock_short", "Stock rule short", NodeCategory.EVENTS,
            List.of(IN_ITEM, IN_LABEL),
            List.of(Port.output("went_short", EVENT, "Went short"), Port.output("recovered", EVENT, "Recovered"),
                    Port.output("short", YES_NO, "Short")),
            List.of(ANY_ITEM, DEVICE_LABEL), 1, false, List.of(stock(StorageWatch.STOCK_FLAGS)),
            StorageNodes::stockShort, NodeHints.NONE);

    // Machine pools (M7L2 row 17)
    /** How many members a machine pool has and how many of them are idle or busy now. */
    public static final NodeType POOL_STATUS = register("pool_status", "Pool status", NodeCategory.READ,
            List.of(IN_LABEL),
            List.of(Port.output("members", NUMBER, "Members"), Port.output("idle", NUMBER, "Idle"),
                    Port.output("busy", NUMBER, "Busy"), Port.output("any_idle", YES_NO, "Any idle")),
            List.of(DEVICE_LABEL, Pools.idleValue(false), Pools.idleWhen(), Pools.idleLimit()), 0, false,
            List.of(pool(StorageWatch.POOL)), StorageNodes::poolStatus,
            NodeHints.NONE.withCheckPhrase("any_idle", new NodeHints.Phrase(CHECK_POOL_IDLE, "", List.of(LABEL_NAME)))
                    .withSentence(settings -> Pools.noIdleValue(settings)
                            ? Optional.of(LogicLang.PREFIX + "node.pool_status.any_sentence")
                            : Optional.empty())
                    // The idle condition applies only once a sensor value says what idle is.
                    .withSettingShown(
                            (name, settings) -> !(name.equals(Pools.IDLE_WHEN) || name.equals(Pools.IDLE_LIMIT))
                                    || !Pools.noIdleValue(settings)));
    /**
     * Fires when members of a machine pool turn idle, with how many did since the last run. Needs an idle value; the
     * first look after a change of the pool's devices fires nothing.
     */
    public static final NodeType POOL_MEMBER_IDLE = register("pool_member_idle", "Pool member turns idle",
            NodeCategory.EVENTS, List.of(IN_LABEL),
            List.of(Port.output("turned_idle", EVENT, "Turned idle"), Port.output("count", NUMBER, "Count")),
            List.of(DEVICE_LABEL, Pools.idleValue(true), Pools.idleWhen(), Pools.idleLimit()), 0, false,
            List.of(pool(StorageWatch.POOL_IDLE)), context -> amountEvent(context, 0, 1), NodeHints.NONE);

    // Load shedding (M7L2 row 21)
    /** The network's load shedding level (0 to 4) and whether any device is paused for low power. */
    public static final NodeType SHED_LEVEL = register("shed_level", "Load shedding level", NodeCategory.READ,
            List.of(), List.of(Port.output("level", NUMBER, "Level"), Port.output("shedding", YES_NO, "Shedding")),
            List.of(), 0, false, List.of(LogicWatch.of(StorageWatch.SHED_LEVEL)), StorageNodes::shedLevel,
            NodeHints.NONE);
    /** Fires when the load shedding level changes; nothing on the first look. */
    public static final NodeType SHEDDING_CHANGES = register("shedding_changes", "Load shedding changes",
            NodeCategory.EVENTS, List.of(),
            List.of(Port.output("changed", EVENT, "Changed"), Port.output("level", NUMBER, "Level")), List.of(), 1,
            false, List.of(LogicWatch.of(StorageWatch.SHED_LEVEL)), StorageNodes::sheddingChanges, NodeHints.NONE);

    static {
        describe(COUNT_CROSSES, "Fires when an item's count in the network (or in labelled devices) goes past a limit.",
                "when the count of {item} in {label} goes {mode} {threshold}");
        describe(POWER_CHANGES, "Fires when the network gains or loses power.",
                "when the network's power goes on or off");
        describe(JOB_FINISHED, "Fires when a crafting job for the item (or any job) finishes.",
                "when a crafting job for {item} finishes");
        describe(SENSOR_CROSSES, "Fires when a value a labelled sensor reads goes past a limit.",
                "when {value} of sensor {label} goes {mode} {threshold}");
        describe(LINK_OVERLOADED,
                "Fires when the busiest link on a device's route uses more than a share of its channels.",
                "when the link to {label} uses over {threshold}% of its channels");
        describe(LABEL_DEVICES, "Fires when a device with the label joins or leaves the network.",
                "when a device labelled {label} is added or removed");
        describe(STORAGE_FULL, "Fires when a drive cell, bulk drive or storage chest fills up.",
                "when storage in {label} fills up");
        describe(ITEM_ARRIVES,
                "Fires when the first of an item comes into the network (or labelled storage), and when the last one goes.",
                "when {item} arrives in or leaves {label}");
        describe(ALARM_CHANGES, "Fires when an alarm of the network's controller is raised, and when one clears.",
                "when a {alarm_kind} alarm is raised or cleared");
        describe(ITEM_COUNT, "How many of an item the network (or labelled devices) holds.",
                "the count of {item} in {label}");
        describe(SENSOR_VALUE, "A value a labelled sensor reads.", "{value} of sensor {label}");
        describe(DEVICE_STATE, "Whether some device with the label is switched on.", "whether {label} is on");
        describe(FLUID_AMOUNT,
                "How many millibuckets of a fluid, or of every fluid in a tag, the network (or labelled devices) holds.",
                "the amount of {fluid} in {label}");
        describe(ENERGY,
                "MU stored in the network (or in labelled energy cells and controllers), its capacity and how full it is.",
                "the energy stored in {label}");
        describe(FREE_SPACE, "Free and total bytes of the storage cells in the network (or in labelled drives).",
                "the free bytes in {label}");
        describe(CRAFT_STATUS,
                "Whether a crafting job for the item (any item when empty) runs, how many wait, and the free CPUs.",
                "whether {item} is being crafted");
        describe(COUNT_BY_TAG, "How many items of a tag the network (or labelled devices) holds.",
                "the count of {tag} in {label}");
        describe(ITEM_MOVES, "Fires when items move into or out of the network through labelled devices.",
                "when {item} moves {direction} through {label}");
        describe(CRAFT_FAILED,
                "Fires when a crafting job for the item stops because something is missing. \"Missing item\" is the first item it lacked; craft it or name it in a notice with {item}.",
                "when a crafting job for {item} fails for lack of an item");
        describe(PLAYER_USES_TERMINAL, "Fires when a player opens a terminal of the network.",
                "when a player opens terminal {label}");
        describe(TASK_STATE, "Whether a task on a task board is done, and how far its goal is.",
                "task {task} on board {board}");
        describe(STOCK_STATUS,
                "A labelled stock keeper's rule for an item: its amounts, the count, and whether it is crafting or on.",
                "the stock rule for {item} in {label}");
        describe(STOCK_SHORT, "Fires when a stock keeper's rule can't get its item crafted (refused or missing).",
                "when the stock rule for {item} in {label} runs short");
        describe(POOL_STATUS, "How many machines a pool has, and how many of them are idle or busy.",
                "the members of {label}, idle while {idle_value} is {idle_when} {idle_limit}");
        describe(POOL_MEMBER_IDLE, "Fires when machines of a pool turn idle.",
                "when a member of {label} turns idle ({idle_value} is {idle_when} {idle_limit})");
        describe(SHED_LEVEL,
                "How many power priorities low power has paused on the network: 0 none, 1 optional devices, up to 4.",
                "the network's load shedding level");
        describe(SHEDDING_CHANGES,
                "Fires when low power pauses more devices, or the power comes back and resumes them.",
                "when load shedding changes");
        // For each (M7L2 row 18) and a failed job's missing item: the sentences that name the item "it".
        LogicLang.add("node.item_count.each_sentence", "its count in {label}");
        LogicLang.add("node.item_count.each_network_sentence", "its count");
        LogicLang.add("node.stock_status.each_sentence", "its stock rule in {label}");
        LogicLang.add("node.item_count.missing_sentence", "the missing item's count in {label}");
        LogicLang.add("node.item_count.missing_network_sentence", "the missing item's count");
        // Machine pools: the sentence while no idle value is named, so every member counts as idle.
        LogicLang.add("node.pool_status.any_sentence", "the members of {label}; idle check: {idle_value}");
        // A compare a card adds reads an item count.
        CardEdits.compareSource(ITEM_COUNT.id(), "count");
    }

    private StorageNodes() {
    }

    /**
     * Registers Storage's node types and watch kinds with Lib's logic api. Storage calls it right after
     * {@link NodeTypes#init()}, during mod construction, before Lib's common setup freezes the registry.
     */
    public static void init() {
    }

    /**
     * Whether some crossing node reading watch {@code watch} of {@code evaluator}'s graph is past its limit now. The
     * controller asks for link load, which falls with time and no event says so: while it is past, the load is looked
     * at again on a timer.
     */
    public static boolean past(LogicEvaluator<?> evaluator, int watch) {
        CompiledGraph<?> graph = evaluator.graph();
        for (int i = 0; i < graph.readers(watch); i++) {
            int position = graph.readerPosition(watch, i);
            NodeType type = graph.typeAt(position);
            if ((type == COUNT_CROSSES || type == SENSOR_CROSSES || type == LINK_OVERLOADED)
                    && evaluator.memoryAt(position, 0) == Checks.YES) {
                return true;
            }
        }
        return false;
    }

    private static NodeType register(String id, String english, NodeCategory category, List<Port> inputs,
            List<Port> outputs, List<SettingSpec> settings, int memory, boolean common, List<LogicWatch> watches,
            NodeBehaviour behaviour, NodeHints hints) {
        return NodeTypes.registerHosted(id, english, category, inputs, outputs, settings, 1, memory, common, watches,
                behaviour, hints);
    }

    private static void describe(NodeType type, String description, String sentence) {
        NodeTypes.describeHosted(type, description, sentence);
    }

    private static LogicWatch stock(long value) {
        return LogicWatch.of(StorageWatch.STOCK).item(ITEM_NAME).label(LABEL_NAME).number(settings -> value);
    }

    private static LogicWatch pool(StorageWatch kind) {
        return LogicWatch.of(kind).label(LABEL_NAME).name(settings -> settings.text(Pools.IDLE_VALUE).strip())
                .number(Pools::idleCondition);
    }

    /** A stock status yes/no output as a check: its item and the keeper's label. */
    private static NodeHints.Phrase stockPhrase(String key) {
        return new NodeHints.Phrase(key, "", List.of(ITEM_NAME, LABEL_NAME));
    }

    private static String sensorValue(NodeSettingsView settings) {
        return settings.text(VALUE).strip();
    }

    private static String taskName(NodeSettingsView settings) {
        return TaskNames.logicName("network".equals(settings.text(TaskNames.BOARD_SCOPE)),
                settings.text(TaskNames.BOARD), settings.text(TaskNames.TASK));
    }

    /** The index of {@code id} among {@code ids}; the first for an unknown one, as a choice setting reads it. */
    private static int choice(String id, String... ids) {
        for (int i = 0; i < ids.length; i++) {
            if (ids[i].equals(id)) {
                return i;
            }
        }
        return 0;
    }

    private static boolean unlabelled(NodeSettings<?> settings) {
        return settings.text(LABEL_NAME).filter(text -> !text.isBlank()).isEmpty();
    }

    // Behaviours. They run on the server thread during a rule's run and allocate nothing. They set outputs by index,
    // the output's place in its type's list above, which skips the name lookup on every run.

    /**
     * Item arrives or leaves: memory is 0 before the first look, then 1 while none is there and 2 while some is. A
     * count that keeps the item there (or away) changes nothing unless the count output is read, so the host skips that
     * run.
     */
    private static final class Presence implements NodeBehaviour {
        private static final int ARRIVED = 0;
        private static final int LEFT = 1;
        private static final int PRESENT = 2;
        private static final int COUNT = 3;

        @Override
        public void evaluate(NodeContext context) {
            long count = Math.max(0, context.watched(0));
            boolean present = count > 0;
            context.setYes(PRESENT, present);
            context.setNumber(COUNT, count);
            long was = context.memory(0);
            context.setMemory(0, present ? 2 : 1);
            if (was == 1 && present) {
                context.fire(ARRIVED);
            } else if (was == 2 && !present) {
                context.fire(LEFT);
            }
        }

        @Override
        public boolean matters(NodeContext context, int watch, long value) {
            long was = context.memory(0);
            return was == 0 || (value > 0) != (was == 2) || context.isUsed(COUNT);
        }
    }

    /** A state change event: fires when {@code state} differs from the remembered one, not on the first look. */
    private static void changeEvent(NodeContext context, long state, int event) {
        long was = context.memory(0);
        if (state == was) {
            return;
        }
        context.setMemory(0, state);
        if (was != 0) {
            context.fire(event);
        }
    }

    private static void powerChanges(NodeContext context) {
        boolean powered = context.watched(0) != 0;
        context.setYes(1, powered);
        changeEvent(context, powered ? Checks.YES : Checks.NO, 0);
    }

    private static void sheddingChanges(NodeContext context) {
        long level = Math.clamp(context.watched(0), 0, 4);
        context.setNumber(1, level);
        changeEvent(context, level + 1, 0);
    }

    private static void shedLevel(NodeContext context) {
        long level = Math.clamp(context.watched(0), 0, 4);
        context.setNumber(0, level);
        context.setYes(1, level > 0);
    }

    /** A signal that fires an event. */
    private static void event(NodeContext context, int event) {
        if (context.signalled(0)) {
            context.fire(event);
        }
    }

    /** A signal with an amount: the amount since the last run, then the event. */
    private static void amountEvent(NodeContext context, int event, int amount) {
        if (!context.signalled(0)) {
            return;
        }
        context.setNumber(amount, context.signalAmount(0));
        context.fire(event);
    }

    private static void craftFailed(NodeContext context) {
        if (!context.signalled(0)) {
            return;
        }
        context.setNumber(1, context.signalAmount(0));
        if (context.passSignalItem(0, MISSING_ITEM)) {
            context.explain(LogicLang.WHY_MISSING, context.signalAmount(0), 0, context.signalText(0));
        }
        context.fire(0);
    }

    private static void devicesChange(NodeContext context) {
        long count = Math.max(0, context.watched(0));
        context.setNumber(2, count);
        long was = context.memory(0);
        context.setMemory(0, count + 1);
        // 0 is "not looked yet": the first look fires nothing, as for change events.
        if (was != 0 && count + 1 > was) {
            context.fire(0);
        } else if (was != 0 && count + 1 < was) {
            context.fire(1);
        }
    }

    /** The alarm kind setting as the watch's number: the kind's id + 1, 0 for any. */
    private static long alarmKind(NodeSettingsView settings) {
        return choice(settings.text(ALARM_KIND), "any_alarm", "low_power", "storage_full", "craft_stuck", "rule_error",
                "offline");
    }

    private static void alarmChanges(NodeContext context) {
        long count = Math.max(0, context.watched(0));
        context.setYes(2, count > 0);
        context.setNumber(3, count);
        long was = context.memory(0);
        context.setMemory(0, count + 1);
        // 0 is "not looked yet": the first look fires nothing, as for change events.
        if (was != 0 && count + 1 > was) {
            context.fire(0);
        } else if (was != 0 && count + 1 < was) {
            context.fire(1);
        }
    }

    private static void cellsFull(NodeContext context) {
        long full = Math.max(0, context.watched(0));
        context.setYes(1, full > 0);
        context.setNumber(2, full);
        long before = Math.max(0, context.memory(0) - 1);
        context.setMemory(0, full + 1);
        // A cell turning full fires, including one already full on the first look; memory keeps a loaded graph from
        // firing again for the same cells.
        if (full > before) {
            context.fire(0);
        }
    }

    private static void energy(NodeContext context) {
        long stored = Math.clamp(context.watched(0), 0, MAX);
        long capacity = Math.clamp(context.watched(1), 0, MAX);
        context.setNumber(0, stored);
        context.setNumber(1, capacity);
        context.setNumber(2, LogicEvaluator.percent(stored, capacity));
    }

    private static void freeSpace(NodeContext context) {
        long total = Math.clamp(context.watched(1), 0, MAX);
        long used = Math.clamp(context.watched(0), 0, total);
        context.setNumber(0, total - used);
        context.setNumber(1, total);
        context.setNumber(2, LogicEvaluator.percent(used, total));
    }

    private static void craftStatus(NodeContext context) {
        long jobs = Math.max(0, context.watched(0));
        context.setYes(0, (jobs & 1) != 0);
        context.setNumber(1, jobs >>> 1);
        long cpus = Math.max(0, context.watched(1));
        context.setNumber(2, cpus & 0xFFFF_FFFFL);
        context.setNumber(3, cpus >>> 32);
    }

    private static void task(NodeContext context) {
        long value = context.watched(0);
        context.setYes(0, (value & 1) != 0);
        context.setNumber(1, value >>> 1);
    }

    private static void poolStatus(NodeContext context) {
        long status = context.watched(0);
        int members = Pools.members(status);
        int idle = Pools.idleMembers(status);
        context.setNumber(0, members);
        context.setNumber(1, idle);
        context.setNumber(2, members - idle);
        context.setYes(3, idle > 0);
    }

    /**
     * A stock status node: the first matching rule's amounts, the item's count, whether the count is below where the
     * rule starts filling ({@code StockRule#shouldStart}: the restart threshold, or keep when that is 0), whether a job
     * is out and whether the rule is switched on.
     */
    private static void stockStatus(NodeContext context) {
        long keep = Math.max(0, context.watched(0));
        long restart = Math.max(0, context.watched(1));
        long batch = Math.max(0, context.watched(2));
        long flags = context.watched(3);
        long count = Math.max(0, context.watched(4));
        boolean found = (flags & StorageWatch.STOCK_FOUND) != 0;
        context.setNumber(0, keep);
        context.setNumber(1, restart);
        context.setNumber(2, batch);
        context.setNumber(3, count);
        context.setYes(4, found && count < (restart > 0 ? restart : keep));
        context.setYes(5, (flags & StorageWatch.STOCK_RUNNING) != 0);
        context.setYes(6, (flags & StorageWatch.STOCK_ON) != 0);
    }

    private static void stockShort(NodeContext context) {
        long state = (context.watched(0) & StorageWatch.STOCK_SHORT) != 0 ? Checks.YES : Checks.NO;
        context.setYes(2, state == Checks.YES);
        long was = context.memory(0);
        if (state == was) {
            return;
        }
        context.setMemory(0, state);
        // A rule already short on the first look fires, like a crossing past its limit; memory keeps a loaded graph
        // from firing again. "Recovered" needs a short look before it.
        if (state == Checks.YES) {
            context.fire(0);
        } else if (was == Checks.YES) {
            context.fire(1);
        }
    }
}
