package dev.silencebound.maxtech.lib.logic;

import static dev.silencebound.maxtech.lib.logic.PortType.EVENT;
import static dev.silencebound.maxtech.lib.logic.PortType.ITEM;
import static dev.silencebound.maxtech.lib.logic.PortType.LABEL;
import static dev.silencebound.maxtech.lib.logic.PortType.NUMBER;
import static dev.silencebound.maxtech.lib.logic.PortType.YES_NO;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.silencebound.maxtech.lib.api.logic.LogicCategory;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPort;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicSetting;
import dev.silencebound.maxtech.lib.api.logic.LogicSettingKind;
import dev.silencebound.maxtech.lib.api.logic.LogicWatch;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeSettingsView;
import dev.silencebound.maxtech.lib.api.logic.PortShape;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MaxTech's built-in node types (M7L area A), registered with Lib's logic api ({@link LogicRegistry}) as they load,
 * under bare ids reserved for MaxTech and owned by Storage. The evaluator runs them by their {@link Op}. Ids are saved
 * in graphs and must never change.
 *
 * <p>
 * Storage's network reads and events are behaviours it registers itself ({@link #registerHosted}); the network actions
 * still here (crafting, devices, pools, stock keepers, task boards, displays) follow in the actions step of the logic
 * move (PR D2). Lib registers no content of its own.
 */
public final class NodeTypes {
    private static final Map<String, NodeType> BY_ID = new LinkedHashMap<>();
    /** The engine's types for behaviour types, made on first use. */
    private static final Map<String, NodeType> HOSTED = new ConcurrentHashMap<>();
    /** The hints of the host mod's behaviour types ({@link #registerHosted}). */
    private static final Map<String, NodeHints> HINTS = new ConcurrentHashMap<>();
    /**
     * The types the palette's "Common" view lists (owner decision 2026-10-07): the usual events, item count, compare,
     * and/or/not, latch, counter, the main actions, delay and timer. "All" lists every type.
     */
    private static final Set<String> COMMON = Set.of("redstone_changes", "compare", "and", "or", "not", "latch",
            "counter", "device_switch", "redstone_out", "request_craft", "move_items", "notify", "delay", "timer");

    // Setting and port names the compiler and evaluator look up.
    public static final String ITEM_NAME = "item";
    public static final String LABEL_NAME = "label";
    public static final String MODE = "mode";
    public static final String THRESHOLD = "threshold";
    public static final String SWITCH_BACK = "switch_back";
    public static final String UPPER = "upper";
    public static final String VALUE = "value";
    public static final String KIND = "kind";
    public static final String YES = "yes";
    public static final String STEP = "step";
    public static final String TICKS = "ticks";
    public static final String AMOUNT = "amount";
    public static final String PRIORITY = "priority";
    public static final String STRENGTH = "strength";
    public static final String FROM = "from";
    /** A request craft's network (M7L2 row 13): {@code @name} crafts on another network, empty on its own. */
    public static final String NETWORK = "network";
    public static final String TO = "to";
    public static final String TEXT = "text";
    public static final String LOG = "log";
    public static final String TOAST = "toast";
    public static final String CHAT = "chat";
    public static final String DISPLAYS = "displays";
    public static final String INTERVAL = "interval";
    public static final String SECONDS = "seconds";
    public static final String SAMPLES = "samples";
    public static final String WINDOW = "window";
    public static final String LOW = "low";
    public static final String HIGH = "high";
    public static final String INCLUDE_LOW = "include_low";
    public static final String INCLUDE_HIGH = "include_high";
    public static final String FLUID = "fluid";
    public static final String TAG = "tag";
    public static final String SLOT = "slot";
    public static final String PORT_MODE = "port_mode";
    public static final String SCOPE = "scope";
    /** A task node's board and task names (M7C item 15). */
    public static final String BOARD = "board";
    public static final String TASK = "task";
    public static final String DONE = "done";
    public static final String PROGRESS = "progress";
    public static final String BOARD_SCOPE = "board_scope";
    public static final String AGAIN = "again";
    public static final String DIRECTION = "direction";
    public static final String RADIUS = "radius";
    public static final String NAME = "name";
    public static final String RULE = "rule";
    public static final String TIMEOUT = "timeout";
    public static final String HOLD_MOST = "hold";
    public static final String FIELD = "field";
    public static final String CHANNEL = "channel";
    public static final String STRATEGY = "strategy";
    public static final String IDLE_VALUE = "idle_value";
    public static final String IDLE_WHEN = "idle_when";
    public static final String IDLE_LIMIT = "idle_limit";
    /** A run-rule node's settings naming the called rule's parameters its item and amount fill (M7L2 row 19). */
    public static final String ITEM_PARAM = "item_param";
    public static final String AMOUNT_PARAM = "amount_param";

    /**
     * The network redstone channels (M7L2) in dye colour id order, which is a channel's number: choice index 1 is
     * channel 0 (white). Choice 0, "none", addresses the label instead.
     */
    private static final String[] CHANNEL_COLOURS = {"white", "orange", "magenta", "light_blue", "yellow", "lime",
            "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
    private static final String[] CHANNEL_ENGLISH = {"White", "Orange", "Magenta", "Light blue", "Yellow", "Lime",
            "Pink", "Gray", "Light gray", "Cyan", "Purple", "Blue", "Brown", "Green", "Red", "Black"};
    /** Per channel, the lang key of "the red channel" for sentences and cards. */
    private static final String[] CHANNEL_PHRASES = new String[CHANNEL_COLOURS.length];

    /** Most seconds a timer or cooldown waits (a day). */
    public static final long MAX_SECONDS = 86_400;
    /** Most samples a statistics node keeps; its memory is a ring of this size, allocated once. */
    public static final int STATS_RING = 32;
    /** Most seconds a statistics node looks back. */
    public static final long MAX_STATS_SECONDS = 3_600;
    /** Game ticks per second, for settings in seconds. */
    public static final long TICKS_PER_SECOND = 20;

    /** Most ticks a delay waits (an hour). */
    public static final long MAX_DELAY_TICKS = 72_000;
    /** Most a priority setting can be, either way. */
    public static final long MAX_PRIORITY = Integer.MAX_VALUE;
    /** Most blocks a player-nearby node looks around; {@code logic.playerRadiusMax} may allow less. */
    public static final long MAX_RADIUS = 64;
    /** Most events one wait-until node holds; its memory has room for this many. */
    public static final int MAX_HELD = 16;

    private static final long MAX = SettingSpec.MAX_NUMBER;

    // Shared pieces.
    public static final Port IN_ITEM = Port.optional(ITEM_NAME, ITEM, "Item");
    public static final Port IN_LABEL = Port.optional(LABEL_NAME, LABEL, "Label");
    public static final Port IN_DO = Port.required("do", EVENT, "When");
    public static final SettingSpec ITEM_SETTING = SettingSpec.item(ITEM_NAME, true, "Item");
    public static final SettingSpec ANY_ITEM = SettingSpec.item(ITEM_NAME, false, "Item");
    public static final SettingSpec NETWORK_LABEL = SettingSpec.label(LABEL_NAME, false, "Label");
    public static final SettingSpec DEVICE_LABEL = SettingSpec.label(LABEL_NAME, true, "Label");
    public static final SettingSpec THRESHOLD_SETTING = SettingSpec.number(THRESHOLD, -MAX, MAX, 0, "Limit");
    /** Which network redstone channel a redstone node uses instead of its label; "none" keeps the label. */
    private static final SettingSpec CHANNEL_SETTING = channelSetting();
    public static final SettingSpec SWITCH_BACK_SETTING = SettingSpec.number(SWITCH_BACK, -MAX, MAX, 0,
            "Switch back at");

    // Events
    public static final NodeType REDSTONE_CHANGES = register("redstone_changes", "Redstone changes",
            NodeCategory.EVENTS, Op.REDSTONE_CHANGES, List.of(IN_LABEL),
            List.of(Port.output("changed", EVENT, "Changed"), Port.output(STRENGTH, NUMBER, "Strength")),
            List.of(NETWORK_LABEL, CHANNEL_SETTING), 1, 1, false);

    // Read
    /**
     * The strongest redstone signal, 0 to 15, into the controller (empty label) or into any device with the label, and
     * whether there is any; a plain read of what {@link #REDSTONE_CHANGES} watches.
     */
    public static final NodeType REDSTONE_STRENGTH = register("redstone_strength", "Redstone strength",
            NodeCategory.READ, Op.REDSTONE_STRENGTH, List.of(IN_LABEL),
            List.of(Port.output(STRENGTH, NUMBER, "Strength"), Port.output("powered", YES_NO, "Powered")),
            List.of(NETWORK_LABEL, CHANNEL_SETTING), 1, 0, false);
    /** One output whose type the kind setting picks; the outputs here are in the kind choice's order. */
    public static final NodeType CONSTANT = register("constant", "Constant", NodeCategory.READ, Op.CONSTANT, List.of(),
            List.of(Port.output(VALUE, NUMBER, "Value"), Port.output(VALUE, YES_NO, "Value"),
                    Port.output(VALUE, ITEM, "Value"), Port.output(VALUE, LABEL, "Value")),
            List.of(SettingSpec.choice(KIND, "Kind", "number", "Number", "yes_no", "Yes/no", "item", "Item", "label",
                    "Label"), SettingSpec.number(VALUE, -MAX, MAX, 0, "Value"), SettingSpec.flag(YES, true, "Yes"),
                    ANY_ITEM, NETWORK_LABEL),
            1, 0, false);

    // Check
    /**
     * The limit is a setting, or a number wired into its "Limit" input (M7L2 row 19, so a rule's parameter can set it);
     * a wired limit has no switch-back.
     */
    public static final NodeType COMPARE = register("compare", "Compare", NodeCategory.CHECK, Op.COMPARE,
            List.of(Port.required(VALUE, NUMBER, "Value"), Port.optional(THRESHOLD, NUMBER, "Limit")),
            List.of(Port.output("result", YES_NO, "Result"), Port.output("turned_yes", EVENT, "Turned yes"),
                    Port.output("turned_no", EVENT, "Turned no")),
            List.of(SettingSpec.choice(MODE, "Mode", "above", "Above", "below", "Below", "between", "Between", "equal",
                    "Equal"), THRESHOLD_SETTING, SettingSpec.number(UPPER, -MAX, MAX, 0, "Upper limit"),
                    SWITCH_BACK_SETTING),
            1, 1, false);
    public static final NodeType AND = register("and", "And", NodeCategory.CHECK, Op.AND,
            List.of(Port.required("a", YES_NO, "A"), Port.required("b", YES_NO, "B")),
            List.of(Port.output("result", YES_NO, "Result")), List.of(), 1, 0, false);
    public static final NodeType OR = register("or", "Or", NodeCategory.CHECK, Op.OR,
            List.of(Port.required("a", YES_NO, "A"), Port.required("b", YES_NO, "B")),
            List.of(Port.output("result", YES_NO, "Result")), List.of(), 1, 0, false);
    public static final NodeType NOT = register("not", "Not", NodeCategory.CHECK, Op.NOT,
            List.of(Port.required(VALUE, YES_NO, "Value")), List.of(Port.output("result", YES_NO, "Result")), List.of(),
            1, 0, false);
    public static final NodeType IF = register("if", "If", NodeCategory.CHECK, Op.IF,
            List.of(Port.required("when", EVENT, "When"), Port.required("condition", YES_NO, "Condition")),
            List.of(Port.output("then", EVENT, "Then"), Port.output("otherwise", EVENT, "Otherwise")), List.of(), 1, 0,
            false);

    // Remember
    public static final NodeType LATCH = register("latch", "Latch", NodeCategory.REMEMBER, Op.LATCH,
            List.of(Port.required("set", EVENT, "Set"), Port.optional("reset", EVENT, "Reset")),
            List.of(Port.output("state", YES_NO, "State")), List.of(), 1, 1, true);
    public static final NodeType COUNTER = register("counter", "Counter", NodeCategory.REMEMBER, Op.COUNTER,
            List.of(Port.required("up", EVENT, "Count up"), Port.optional("down", EVENT, "Count down"),
                    Port.optional("reset", EVENT, "Reset")),
            List.of(Port.output("count", NUMBER, "Count")), List.of(SettingSpec.number(STEP, 1, MAX, 1, "Step")), 1, 1,
            true);
    public static final NodeType HOLD = register("hold", "Remember value", NodeCategory.REMEMBER, Op.HOLD,
            List.of(Port.required(VALUE, NUMBER, "Value"), Port.required("store", EVENT, "Store")),
            List.of(Port.output(VALUE, NUMBER, "Value")), List.of(), 1, 1, true);

    // Act
    public static final NodeType DEVICE_SWITCH = register("device_switch", "Switch device", NodeCategory.ACT,
            Op.DEVICE_SWITCH, List.of(Port.required("on", YES_NO, "On"), IN_LABEL), List.of(), List.of(DEVICE_LABEL), 2,
            1, false);
    public static final NodeType SET_PRIORITY = register("set_priority", "Set priority", NodeCategory.ACT,
            Op.SET_PRIORITY, List.of(IN_DO, Port.optional(PRIORITY, NUMBER, "Priority"), IN_LABEL), List.of(),
            List.of(DEVICE_LABEL, SettingSpec.number(PRIORITY, -MAX_PRIORITY, MAX_PRIORITY, 0, "Priority")), 2, 0,
            false);
    public static final NodeType REDSTONE_OUT = register("redstone_out", "Redstone out", NodeCategory.ACT,
            Op.REDSTONE_OUT,
            List.of(Port.optional("on", YES_NO, 1, "On"), Port.optional(STRENGTH, NUMBER, "Strength"), IN_LABEL),
            List.of(), List.of(DEVICE_LABEL, SettingSpec.number(STRENGTH, 0, 15, 15, "Strength"), CHANNEL_SETTING), 2,
            1, false);
    public static final NodeType REQUEST_CRAFT = register(
            "request_craft", "Request craft", NodeCategory.ACT, Op.REQUEST_CRAFT,
            List.of(IN_DO, IN_ITEM, Port.optional(AMOUNT, NUMBER, "Amount")), List.of(), List.of(ITEM_SETTING,
                    SettingSpec.number(AMOUNT, 1, MAX, 1, "Amount"), SettingSpec.label(NETWORK, false, "Network")),
            2, 0, false);
    /** Moves between the network's storage and labelled devices; an empty label is the network's storage. */
    public static final NodeType MOVE_ITEMS = register("move_items", "Move items", NodeCategory.ACT, Op.MOVE_ITEMS,
            List.of(IN_DO, IN_ITEM, Port.optional(AMOUNT, NUMBER, "Amount"), Port.optional(FROM, LABEL, "From"),
                    Port.optional(TO, LABEL, "To")),
            List.of(), List.of(ITEM_SETTING, SettingSpec.label(FROM, false, "From"), SettingSpec.label(TO, false, "To"),
                    SettingSpec.number(AMOUNT, 1, MAX, 64, "Amount")),
            4, 0, false);
    public static final NodeType NOTIFY = register("notify", "Notify", NodeCategory.ACT, Op.NOTIFY, List.of(IN_DO),
            List.of(),
            List.of(SettingSpec.text(TEXT, true, "Message"), SettingSpec.flag(LOG, true, "Network log"),
                    SettingSpec.flag(TOAST, true, "Team toast"), SettingSpec.flag(CHAT, false, "Team chat"),
                    SettingSpec.flag(DISPLAYS, false, "Bound displays")),
            2, 0, false);

    // Time
    /**
     * Fires "done" a set number of ticks after "start", through one scheduled wake (never polling). A start while it is
     * already counting down is ignored, not a restart, so a trigger that keeps firing cannot push "done" back forever;
     * the why trace says so. The due time is remembered across saves.
     */
    public static final NodeType DELAY = register("delay", "Delay", NodeCategory.TIME, Op.DELAY,
            List.of(Port.required("start", EVENT, "Start")), List.of(Port.output("done", EVENT, "Done")),
            List.of(SettingSpec.number(TICKS, 1, MAX_DELAY_TICKS, 20, "Ticks")), 1, 1, true);

    // Extra node types, batch 1 (owner decision 2026-10-07: many node types). Ids are saved like the ones above.

    /**
     * Fires every {@code interval} seconds while "on" is yes (unwired: always), through one scheduled wake at the due
     * tick, never polling. It first fires one interval after it starts; a run that comes late (the budget, an unloaded
     * network) fires once and counts the next interval from then, so it never fires in a burst. The due tick is
     * remembered across saves.
     */
    public static final NodeType TIMER = register("timer", "Timer", NodeCategory.EVENTS, Op.TIMER,
            List.of(Port.optional("on", YES_NO, 1, "On")), List.of(Port.output("fired", EVENT, "Fired")),
            List.of(SettingSpec.number(INTERVAL, 1, MAX_SECONDS, 10, "Every (seconds)")), 1, 1, false);
    /**
     * Fires once when the graph starts: saved, switched on, or loaded with the world or its chunk. Not when the network
     * merely comes back online.
     */
    public static final NodeType GRAPH_START = register("graph_start", "Graph starts", NodeCategory.EVENTS,
            Op.GRAPH_START, List.of(), List.of(Port.output("started", EVENT, "Started")), List.of(), 1, 0, false);
    /** Day turned to night or back in the controller's level; nothing on the first look. */
    public static final NodeType DAYTIME_CHANGES = register("daytime_changes", "Day or night begins",
            NodeCategory.EVENTS, Op.DAYTIME_CHANGES, List.of(), List.of(Port.output("day_began", EVENT, "Day began"),
                    Port.output("night_began", EVENT, "Night began"), Port.output("day", YES_NO, "Day")),
            List.of(), 1, 1, false);
    /** The weather in the controller's level changed between clear, rain and thunder; nothing on the first look. */
    public static final NodeType WEATHER_CHANGES = register("weather_changes", "Weather changes", NodeCategory.EVENTS,
            Op.WEATHER_CHANGES, List.of(),
            List.of(Port.output("changed", EVENT, "Changed"), Port.output("weather", NUMBER, "Weather")), List.of(), 1,
            1, false);

    /** Whether it is day, and the time of day in ticks (0 to 23999; 0 is sunrise), read afresh on every run. */
    public static final NodeType DAYTIME = register("daytime", "Daytime", NodeCategory.READ, Op.DAYTIME, List.of(),
            List.of(Port.output("day", YES_NO, "Day"), Port.output("time", NUMBER, "Time of day")), List.of(), 1, 0,
            false);
    /** The weather: 0 clear, 1 rain, 2 thunder, and whether it rains (or thunders). */
    public static final NodeType WEATHER = register("weather", "Weather", NodeCategory.READ, Op.WEATHER, List.of(),
            List.of(Port.output("weather", NUMBER, "Weather"), Port.output("raining", YES_NO, "Raining")), List.of(), 1,
            0, false);

    /**
     * Arithmetic on two numbers. Dividing (or taking the remainder) by zero gives 0 and says so in the why line;
     * results are kept within the number range.
     */
    public static final NodeType MATH = register("math", "Math", NodeCategory.CHECK, Op.MATH,
            List.of(Port.optional("a", NUMBER, "A"), Port.optional("b", NUMBER, "B")),
            List.of(Port.output("result", NUMBER, "Result")),
            List.of(SettingSpec.choice("operation", "Operation", "add", "Add", "subtract", "Subtract", "multiply",
                    "Multiply", "divide", "Divide", "min", "Smaller", "max", "Larger", "modulo", "Remainder"),
                    SettingSpec.number("a", -MAX, MAX, 0, "A"), SettingSpec.number("b", -MAX, MAX, 0, "B")),
            1, 0, false);
    /** Whether a number lies between a low and a high bound, each included or not; swapped bounds are put right. */
    public static final NodeType BETWEEN = register(
            "between", "Between", NodeCategory.CHECK, Op.BETWEEN, List.of(Port.required(VALUE, NUMBER, "Value"),
                    Port.optional(LOW, NUMBER, "Low"), Port.optional(HIGH, NUMBER, "High")),
            List.of(Port.output("result", YES_NO, "Result")),
            List.of(SettingSpec.number(LOW, -MAX, MAX, 0, "Low"), SettingSpec.number(HIGH, -MAX, MAX, 100, "High"),
                    SettingSpec.flag(INCLUDE_LOW, true, "Include low"),
                    SettingSpec.flag(INCLUDE_HIGH, true, "Include high")),
            1, 0, false);
    /** Picks A while "choose A" is yes, else B. */
    public static final NodeType SELECT = register("select", "Select", NodeCategory.CHECK, Op.SELECT,
            List.of(Port.required("choose", YES_NO, "Choose A"), Port.optional("a", NUMBER, "A"),
                    Port.optional("b", NUMBER, "B")),
            List.of(Port.output(VALUE, NUMBER, "Value")),
            List.of(SettingSpec.number("a", -MAX, MAX, 0, "A"), SettingSpec.number("b", -MAX, MAX, 0, "B")), 1, 0,
            false);
    public static final NodeType XOR = register("xor", "Either, not both", NodeCategory.CHECK, Op.XOR,
            List.of(Port.required("a", YES_NO, "A"), Port.required("b", YES_NO, "B")),
            List.of(Port.output("result", YES_NO, "Result")), List.of(), 1, 0, false);

    /** Each event into "flip" turns the state over; reset turns it off and wins. */
    public static final NodeType TOGGLE = register("toggle", "Toggle", NodeCategory.REMEMBER, Op.TOGGLE,
            List.of(Port.required("flip", EVENT, "Flip"), Port.optional("reset", EVENT, "Reset")),
            List.of(Port.output("state", YES_NO, "State")), List.of(), 1, 1, true);
    /** Turns a yes/no into events when it changes; nothing on the first look, nothing again after a load. */
    public static final NodeType EDGE = register("edge", "Turns yes or no", NodeCategory.REMEMBER, Op.EDGE,
            List.of(Port.required(VALUE, YES_NO, "Value")),
            List.of(Port.output("turned_yes", EVENT, "Turned yes"), Port.output("turned_no", EVENT, "Turned no")),
            List.of(), 1, 1, true);
    /**
     * Average, lowest and highest of a number over its last samples or its samples of the last seconds. It samples when
     * "sample" fires, or, unwired, whenever the value changes. Memory is a fixed ring of {@link #STATS_RING} samples;
     * with no sample in the window the outputs are the value itself. In the seconds window it wakes once when its
     * oldest sample leaves the window.
     */
    public static final NodeType STATS = register("stats", "Statistics", NodeCategory.REMEMBER, Op.STATS,
            List.of(Port.required(VALUE, NUMBER, "Value"), Port.optional("sample", EVENT, "Sample")),
            List.of(Port.output("average", NUMBER, "Average"), Port.output("min", NUMBER, "Lowest"),
                    Port.output("max", NUMBER, "Highest")),
            List.of(SettingSpec.choice(WINDOW, "Window", "samples", "Last samples", "seconds", "Last seconds"),
                    SettingSpec.number(SAMPLES, 1, STATS_RING, 10, "Samples"),
                    SettingSpec.number(SECONDS, 1, MAX_STATS_SECONDS, 60, "Seconds")),
            8, LogicEvaluator.STATS_MEMORY, true);
    /**
     * How fast a number changes, per second, from the difference to the previous sample and the game time between them.
     * It samples when "sample" fires, or, unwired, whenever the value changes (so it shows the last rate seen until the
     * value changes again; wire a timer into "sample" to see it fall to 0).
     */
    public static final NodeType CHANGE_RATE = register("change_rate", "Change per second", NodeCategory.REMEMBER,
            Op.CHANGE_RATE, List.of(Port.required(VALUE, NUMBER, "Value"), Port.optional("sample", EVENT, "Sample")),
            List.of(Port.output("rate", NUMBER, "Per second")), List.of(), 3, 3, true);

    /**
     * Lets an event through at most once every so many seconds; the ones in between are dropped and the why line says
     * how long is left. The time it last let one through is remembered across saves.
     */
    public static final NodeType COOLDOWN = register("cooldown", "Cooldown", NodeCategory.TIME, Op.COOLDOWN,
            List.of(Port.required("in", EVENT, "Event")), List.of(Port.output("passed", EVENT, "Let through")),
            List.of(SettingSpec.number(SECONDS, 1, MAX_SECONDS, 5, "Seconds")), 1, 1, false);

    // Extra node types, batch 2: reads. Ids are saved like the ones above.

    // Extra node types, batch 3: actions. Ids are saved like the ones above.

    /**
     * Cancels the waiting and running crafting jobs for an item on the network, or only those this graph requested
     * (tracked while the controller is loaded). Through the job queue's cancel, which gives back what a job holds; jobs
     * the controller's owner may not cancel are left alone.
     */
    public static final NodeType CANCEL_CRAFT = register("cancel_craft", "Cancel craft", NodeCategory.ACT,
            Op.CANCEL_CRAFT, List.of(IN_DO, IN_ITEM), List.of(),
            List.of(ITEM_SETTING,
                    SettingSpec.choice(SCOPE, "Which jobs", "all", "Every job for it", "own", "Only this graph's")),
            2, 0, false);
    /**
     * Turns the labelled condition switches in logic mode on for a number of ticks, then off again through one
     * scheduled wake. A new pulse while one is on starts it again or is ignored (setting). The time it switches off is
     * remembered across saves, so a pulse never stays on.
     */
    public static final NodeType PULSE_REDSTONE = register("pulse_redstone", "Pulse redstone", NodeCategory.ACT,
            Op.PULSE_REDSTONE, List.of(IN_DO, Port.optional(STRENGTH, NUMBER, "Strength"), IN_LABEL), List.of(),
            List.of(DEVICE_LABEL, SettingSpec.number(TICKS, 1, MAX_DELAY_TICKS, 10, "Ticks"),
                    SettingSpec.number(STRENGTH, 0, 15, 15, "Strength"),
                    SettingSpec.choice(AGAIN, "A pulse while on", "restart", "Starts it again", "ignore", "Is ignored"),
                    CHANNEL_SETTING),
            2, 2, false);
    /**
     * Shows a text on the labelled display panels and display parts, as their text source; {@code {a}} and {@code {b}}
     * in it show the inputs. Writes when "when" fires, or, unwired, whenever a or b changes. The controller writes one
     * display at most once per {@code logic.displayWriteTicks}; a later text waits for that and is then shown.
     */
    public static final NodeType WRITE_DISPLAY = register("write_display", "Write to display", NodeCategory.ACT,
            Op.WRITE_DISPLAY,
            List.of(Port.optional("do", EVENT, "When"), Port.optional("a", NUMBER, "A"),
                    Port.optional("b", NUMBER, "B"), IN_LABEL),
            List.of(), List.of(DEVICE_LABEL, SettingSpec.text(TEXT, true, "Message"),
                    SettingSpec.number("a", -MAX, MAX, 0, "A"), SettingSpec.number("b", -MAX, MAX, 0, "B")),
            2, 0, false);
    /**
     * Sets one filter slot of the labelled ports to an item (empty clears it) and, or, switches their mode between
     * import and export, as a player's edit would, saved with the port. Only for an owner allowed to change the port.
     */
    public static final NodeType SET_FILTER = register("set_filter", "Set port filter", NodeCategory.ACT, Op.SET_FILTER,
            List.of(IN_DO, IN_ITEM, IN_LABEL), List.of(),
            List.of(DEVICE_LABEL, SettingSpec.number(SLOT, 0, 9, 1, "Filter slot (0: none)"), ANY_ITEM, SettingSpec
                    .choice(PORT_MODE, "Port mode", "keep", "Keep it", "import", "Import", "export", "Export")),
            2, 0, false);

    // Extra node types, batch 4: hooks. Ids are saved like the ones above.

    /**
     * Players within a radius of a labelled device (or the controller): fires when one comes or leaves. Looked at every
     * {@code logic.playerCheckTicks} while a graph uses it, since no event says a player moved; nothing on the first
     * look.
     */
    public static final NodeType PLAYER_NEARBY = register("player_nearby", "Player nearby", NodeCategory.EVENTS,
            Op.PLAYERS_NEAR, List.of(IN_LABEL),
            List.of(Port.output("came", EVENT, "A player came"), Port.output("left", EVENT, "A player left"),
                    Port.output("near", YES_NO, "Anyone near"), Port.output("players", NUMBER, "Players")),
            List.of(NETWORK_LABEL, SettingSpec.number(RADIUS, 1, MAX_RADIUS, 8, "Radius (blocks)")), 1, 1, false);
    /** Fires when another graph of the controller runs this one ("Run another rule"). */
    public static final NodeType RUN_BY_RULE = register("run_by_rule", "Run by another rule", NodeCategory.EVENTS,
            Op.RULE_CALLED, List.of(), List.of(Port.output("ran", EVENT, "Run")), List.of(), 1, 0, false);
    /**
     * A value shared by the graphs of one controller, by name: a number, or yes/no as 1 and 0. Saved with the
     * controller; 0 until a graph sets it.
     */
    public static final NodeType SHARED_VARIABLE = register("shared_variable", "Shared variable", NodeCategory.READ,
            Op.VARIABLE, List.of(), List.of(Port.output(VALUE, NUMBER, "Value"), Port.output(YES, YES_NO, "Yes")),
            List.of(SettingSpec.text(NAME, true, "Name")), 1, 0, false);
    /**
     * Sets a shared variable of the controller, which every graph reading it sees. Writes when "when" fires, or,
     * unwired, whenever its value changes. The controller holds at most {@code logic.maxVariables} of them.
     */
    public static final NodeType SET_SHARED_VARIABLE = register("set_shared_variable", "Set shared variable",
            NodeCategory.ACT, Op.SET_VARIABLE,
            List.of(Port.optional("do", EVENT, "When"), Port.optional(VALUE, NUMBER, "Value"),
                    Port.optional(YES, YES_NO, 1, "Yes")),
            List.of(),
            List.of(SettingSpec.text(NAME, true, "Name"),
                    SettingSpec.choice(KIND, "Kind", "number", "Number", "yes_no", "Yes/no"),
                    SettingSpec.number(VALUE, -MAX, MAX, 0, "Value")),
            2, 0, false);
    /**
     * Ticks a task on a task board or opens it again (M7C item 15), as a player's right-click would; writes when "when"
     * fires, or, unwired, whenever "done" changes.
     */
    public static final NodeType SET_TASK = register("set_task", "Set task", NodeCategory.ACT, Op.SET_TASK,
            List.of(Port.optional("do", EVENT, "When"), Port.optional(DONE, YES_NO, 1, "Done")), List.of(),
            List.of(SettingSpec.text(BOARD, false, "Board"), SettingSpec.text(TASK, true, "Task"), taskScope()), 2, 0,
            false);
    /**
     * Runs another graph of the same controller, named or by its row number: its "Run by another rule" nodes fire. A
     * graph that would end up running itself is paused with an error; calls nest at most {@code logic.maxRuleDepth}
     * deep.
     */
    public static final NodeType RUN_RULE = register("run_rule", "Run another rule", NodeCategory.ACT, Op.RUN_RULE,
            List.of(IN_DO, IN_ITEM, Port.optional(AMOUNT, NUMBER, "Amount")), List.of(),
            List.of(SettingSpec.text(RULE, true, "Rule (name or row number)"), ANY_ITEM,
                    SettingSpec.text(ITEM_PARAM, false, "Item fills parameter"),
                    SettingSpec.number(AMOUNT, -MAX, MAX, 0, "Amount"),
                    SettingSpec.text(AMOUNT_PARAM, false, "Amount fills parameter")),
            2, 0, false);
    /**
     * Holds each event until a yes/no turns yes, then lets them through one per run, oldest first; an event held longer
     * than the timeout leaves through "gave up" instead. Holds at most a set number; the held events and their timeouts
     * are remembered across saves.
     */
    public static final NodeType WAIT_UNTIL = register("wait_until", "Wait until", NodeCategory.TIME, Op.WAIT_UNTIL,
            List.of(Port.required("in", EVENT, "Event"), Port.required("condition", YES_NO, "Condition")),
            List.of(Port.output("passed", EVENT, "Let through"), Port.output("timed_out", EVENT, "Gave up"),
                    Port.output("held", NUMBER, "Held")),
            List.of(SettingSpec.number(TIMEOUT, 0, MAX_SECONDS, 60, "Give up after (seconds, 0: never)"),
                    SettingSpec.number(HOLD_MOST, 1, MAX_HELD, 4, "Most held")),
            1, 1 + MAX_HELD, false);

    // Logic controls the Stock Keeper (M7L2 row 15). Ids are saved like the ones above.

    /**
     * Switches a labelled stock keeper's rule for the item (every rule when empty) on or off, as its screen's button
     * does. A switched-off rule requests nothing; a job it has out keeps running.
     */
    public static final NodeType STOCK_RULE_SWITCH = register("stock_rule_switch", "Switch stock rule",
            NodeCategory.ACT, Op.STOCK_SWITCH, List.of(Port.required("on", YES_NO, "On"), IN_ITEM, IN_LABEL), List.of(),
            List.of(DEVICE_LABEL, ANY_ITEM), 2, 1, false);
    /**
     * Sets the keep amount, restart threshold or batch of a labelled stock keeper's rule for the item, clamped as the
     * keeper's screen clamps it. Sets it when "when" fires, or, unwired, whenever the amount changes. Only an existing
     * rule changes.
     */
    public static final NodeType STOCK_RULE_SET = register("stock_rule_set", "Set stock amount", NodeCategory.ACT,
            Op.STOCK_SET,
            List.of(Port.optional("do", EVENT, "When"), Port.optional(AMOUNT, NUMBER, "Amount"), IN_ITEM, IN_LABEL),
            List.of(),
            List.of(DEVICE_LABEL, ITEM_SETTING, SettingSpec.choice(FIELD, "Which amount", "keep_amount", "Keep",
                    "restart_below", "Restart below", "batch_size", "Batch"),
                    SettingSpec.number(AMOUNT, 0, MAX, 64, "Amount")),
            2, 0, false);

    // Step sequences (M7L2 row 16). Ids are saved like the ones above.

    /**
     * Named steps run one after another (fill, wait, empty, clean): each step moves on when its "go on" input is yes or
     * its time limit passes, a "go to" input holds the sequence at its step, and "reset" starts again at the first. The
     * step and when its time limit is due are remembered across saves; the time limit is one scheduled wake. See
     * {@link Sequences} for the order in which the inputs count.
     */
    public static final NodeType SEQUENCE = register("sequence", "Step sequence", NodeCategory.REMEMBER, Op.SEQUENCE,
            sequenceInputs(), sequenceOutputs(), sequenceSettings(), 1, Sequences.MEMORY, true);
    /** Yes while the sequence wired in is at a step, named or by number; the compiler resolves the name. */
    public static final NodeType STEP_IS = register("step_is", "Step is", NodeCategory.CHECK, Op.STEP_IS,
            List.of(Port.required(Sequences.STEP, NUMBER, "Step")), List.of(Port.output("result", YES_NO, "Result")),
            List.of(SettingSpec.text(Sequences.WHICH, true, "Step (name or number)")), 1, 0, false);

    // Machine pools (M7L2 row 17). Ids are saved like the ones above. A member is idle while the sensor value named in
    // "idle_value" on its machine meets "idle_when" and "idle_limit"; with no value named every member counts as idle.

    /**
     * Sends items from the network's storage to the idle members of a machine pool (the ports and interfaces with the
     * label) by a strategy: the first idle one, round robin (the turn is saved), the least full, or spread evenly. A
     * member that takes less leaves the rest for the next; members the owner may not change are skipped.
     */
    public static final NodeType MOVE_TO_POOL = register("move_to_pool", "Send to pool", NodeCategory.ACT, Op.POOL_SEND,
            List.of(IN_DO, Port.optional(AMOUNT, NUMBER, "Amount"), IN_ITEM, IN_LABEL), List.of(),
            List.of(SettingSpec.choice(STRATEGY, "Strategy", "first_idle", "First idle", "round_robin", "Round robin",
                    "least_full", "Least full", "spread_evenly", "Spread evenly"), DEVICE_LABEL, ITEM_SETTING,
                    SettingSpec.number(AMOUNT, 1, MAX, 16, "Amount"), idleValue(false), idleWhen(), idleLimit()),
            4, 1, false);

    // For each (M7L2 row 18). The id is saved like the ones above.

    /**
     * Runs the nodes wired from "each" and "item" once per item of a tag, a list or the labelled stock keepers' rules,
     * with "item" carrying the item of that pass, then fires "done". See {@link ForEach} for what the branch may hold
     * and the limits of one run.
     */
    public static final NodeType FOR_EACH = register("for_each", "For each", NodeCategory.CHECK, Op.FOR_EACH,
            List.of(IN_DO),
            List.of(Port.output(ForEach.EACH, EVENT, "Each item"), Port.output(ForEach.ITEM, ITEM, "Item"),
                    Port.output(ForEach.DONE, EVENT, "Done"), Port.output(ForEach.CHECKED, NUMBER, "Items checked")),
            forEachSettings(), 1, 0, false);

    static {
        // Hover descriptions and sentence templates; a sentence's {name} is one of the type's settings or inputs.
        describe(SEQUENCE,
                "Named steps one after another, such as fill, wait and empty: each goes on when its condition is yes or its time runs out.",
                "go through {steps} steps in turn");
        describe(STEP_IS, "Yes while a step sequence is at a step, named or by number.", "{step} is at {which}");
        describe(REDSTONE_CHANGES,
                "Fires when the redstone into the controller or a labelled device, or a network channel, changes.",
                "when the redstone into {label} changes");
        describe(REDSTONE_STRENGTH,
                "The strongest redstone signal (0 to 15) into the controller or a labelled device, or a network channel's value.",
                "the redstone strength into {label}");
        describe(CONSTANT, "A fixed number, yes/no, item or label.", "the {kind} {value}");
        describe(COMPARE, "Checks a number against a limit, with a switch-back value so it does not flicker.",
                "{value} is {mode} {threshold}");
        describe(AND, "Yes while both inputs are yes.", "{a} and {b}");
        describe(OR, "Yes while either input is yes.", "{a} or {b}");
        describe(NOT, "Turns yes into no and no into yes.", "not {value}");
        describe(IF, "Passes an event on to Then or Otherwise, by a condition.", "when {when}, if {condition}");
        describe(LATCH, "Turns on at Set and stays on until Reset.", "on after {set} until {reset}");
        describe(COUNTER, "Counts events up or down by a step.", "count {up} in steps of {step}");
        describe(HOLD, "Remembers a number when Store fires.", "{value} as it was at {store}");
        describe(DEVICE_SWITCH, "Switches labelled devices on or off.", "switch {label} on while {on}");
        describe(SET_PRIORITY, "Sets the storage priority of labelled devices.",
                "set the priority of {label} to {priority}");
        describe(REDSTONE_OUT,
                "Sends redstone from labelled condition switches in logic mode, or onto a network channel.",
                "send redstone {strength} from {label} while {on}");
        describe(REQUEST_CRAFT,
                "Asks the network (or another one, named as @name) to craft an item, once while a craft of it runs.",
                "craft {amount} {item}");
        LogicLang.add("node.request_craft.network_sentence", "craft {amount} {item} on {network}");
        describe(MOVE_ITEMS, "Moves items between the network's storage and labelled ports or interfaces.",
                "move {amount} {item} from {from} to {to}");
        describe(NOTIFY, "Posts a message to the network's log, the team or displays.", "notify \"{text}\"");
        describe(DELAY, "Fires Done a number of ticks after Start.", "{ticks} ticks after {start}");
        describe(TIMER, "Fires every so many seconds, without costing anything in between.",
                "every {interval} seconds");
        describe(GRAPH_START,
                "Fires once each time the graph is saved (every edit), switched on or loaded with the world.",
                "when the graph starts");
        describe(DAYTIME_CHANGES, "Fires when day or night begins where the controller is.",
                "when day or night begins");
        describe(WEATHER_CHANGES, "Fires when the weather turns clear, rainy or stormy.", "when the weather changes");
        describe(DAYTIME, "Whether it is day, and the time of day in ticks (0 at sunrise).",
                "whether it is day and the time of day");
        describe(WEATHER, "The weather: 0 clear, 1 rain, 2 thunder.", "the weather");
        describe(MATH, "Adds, subtracts, multiplies or divides two numbers, or takes the smaller, larger or remainder.",
                "{a} {operation} {b}");
        describe(BETWEEN, "Yes while a number is between a low and a high bound.",
                "{value} is between {low} and {high}");
        describe(SELECT, "Passes on A while the choice is yes, otherwise B.", "{a} if {choose}, else {b}");
        describe(XOR, "Yes while exactly one input is yes.", "either {a} or {b}, not both");
        describe(TOGGLE, "Each event flips it between on and off.", "flip on and off at {flip}");
        describe(EDGE, "Fires when a yes/no turns yes, or turns no.", "when {value} turns yes or no");
        describe(STATS, "The average, lowest and highest of a number over its last samples or seconds.",
                "the average of {value} over the {window}");
        describe(CHANGE_RATE, "How fast a number changes, per second.", "how fast {value} changes per second");
        describe(COOLDOWN, "Lets an event through at most once every so many seconds.",
                "{in} at most every {seconds} seconds");
        describe(CANCEL_CRAFT, "Cancels crafting jobs for an item; what they hold goes back to storage.",
                "cancel the crafts of {item} ({scope})");
        describe(PULSE_REDSTONE,
                "Turns labelled condition switches in logic mode, or a network channel, on for some ticks, then off.",
                "pulse redstone {strength} from {label} for {ticks} ticks");
        describe(WRITE_DISPLAY, "Shows a text on labelled display panels; {a} and {b} in it show the inputs.",
                "show \"{text}\" on {label}");
        describe(SET_FILTER, "Sets a filter slot of labelled ports to an item, or switches them to import or export.",
                "set filter slot {slot} of {label} to {item}, port mode {port_mode}");
        describe(PLAYER_NEARBY, "Fires when a player comes within a radius of a labelled device, or leaves it.",
                "when a player comes within {radius} blocks of {label}");
        describe(RUN_BY_RULE, "Fires when another graph of this controller runs this one.",
                "when another rule runs this one");
        describe(SET_TASK, "Ticks a task on a task board, or opens it again.", "set task {task} on board {board}");
        describe(SHARED_VARIABLE, "A value the graphs of this controller share by name.", "the shared value {name}");
        describe(SET_SHARED_VARIABLE, "Sets a value the graphs of this controller share by name.",
                "set shared value {name} ({kind})");
        describe(RUN_RULE,
                "Runs another graph of this controller, by name or row number; can fill that rule's parameters with an item and an amount.",
                "run rule {rule}");
        describe(WAIT_UNTIL, "Holds events until a yes/no turns yes, or gives up after a while.",
                "hold {in} until {condition}, giving up after {timeout} seconds");
        describe(STOCK_RULE_SWITCH, "Switches a labelled stock keeper's rule (or all of them) on or off.",
                "switch the stock rule for {item} in {label} on while {on}");
        describe(STOCK_RULE_SET, "Sets the keep, restart or batch amount of a labelled stock keeper's rule.",
                "set {field} of the stock rule for {item} in {label} to {amount}");
        describe(MOVE_TO_POOL, "Sends items to the idle machines of a pool: ports or interfaces sharing a label.",
                "send {amount} {item} to the idle members of {label} ({strategy}), idle while {idle_value} is {idle_when} {idle_limit}");
        describe(FOR_EACH,
                "Runs the nodes after it once for each item of a tag, a list or a stock keeper's rules, then fires Done.",
                "for each item of {source}");
        // For each (M7L2 row 18): sentences of the nodes whose item comes from a For each's "item" ("it").
        LogicLang.add("node.request_craft.each_sentence", "craft {amount} of it");
        LogicLang.add("node.move_items.each_sentence", "move {amount} of it from {from} to {to}");
        LogicLang.add("node.move_to_pool.each_sentence",
                "send {amount} of it to the idle members of {label} ({strategy}), idle while {idle_value} is {idle_when} {idle_limit}");
        LogicLang.add("node.move_to_pool.each_any_sentence",
                "send {amount} of it to the members of {label} ({strategy}); idle check: {idle_value}");
        LogicLang.add("node.cancel_craft.each_sentence", "cancel the crafts of it ({scope})");
        // A failed job's missing item (M7L2): sentences of the nodes whose item comes from "missing item".
        LogicLang.add("node.request_craft.missing_sentence", "craft {amount} of the missing item");
        LogicLang.add("node.move_items.missing_sentence", "move {amount} of the missing item from {from} to {to}");
        LogicLang.add("node.move_to_pool.missing_sentence",
                "send {amount} of the missing item to the idle members of {label} ({strategy}), idle while {idle_value} is {idle_when} {idle_limit}");
        LogicLang.add("node.move_to_pool.missing_any_sentence",
                "send {amount} of the missing item to the members of {label} ({strategy}); idle check: {idle_value}");
        LogicLang.add("node.cancel_craft.missing_sentence", "cancel the crafts of the missing item ({scope})");
        // Machine pools (M7L2): the sentence while no idle value is named, so every member counts as idle.
        LogicLang.add("node.move_to_pool.any_sentence",
                "send {amount} {item} to the members of {label} ({strategy}); idle check: {idle_value}");
        // Network redstone channels (M7L2): the sentence when the channel setting replaces the label.
        LogicLang.add("node.redstone_changes.channel_sentence", "when {label} changes");
        LogicLang.add("node.redstone_strength.channel_sentence", "the value of {label}");
        LogicLang.add("node.redstone_out.channel_sentence", "set {label} to {strength} while {on}");
        LogicLang.add("node.pulse_redstone.channel_sentence", "pulse {label} at {strength} for {ticks} ticks");
    }

    // Rules with parameters (M7L2 row 19). The id is saved like the ones above.

    /**
     * A value the rule takes as an input, by name: a number, yes/no, item (or tag) or label, with a default. Inside the
     * rule it reads like a Constant. A copy of the rule "with values" ({@link Parameters}) and a run-rule node's
     * arguments give it other values; in a rule with a "Run by another rule" node every node reading a parameter runs
     * once per call.
     */
    public static final NodeType PARAMETER = register("parameter", "Parameter", NodeCategory.READ, Op.PARAMETER,
            List.of(),
            List.of(Port.output(VALUE, NUMBER, "Value"), Port.output(VALUE, YES_NO, "Value"),
                    Port.output(VALUE, ITEM, "Value"), Port.output(VALUE, LABEL, "Value")),
            List.of(SettingSpec.text(NAME, true, "Name"),
                    SettingSpec.choice(KIND, "Kind", "number", "Number", "yes_no", "Yes/no", "item", "Item", "label",
                            "Label"),
                    SettingSpec.number(VALUE, -MAX, MAX, 0, "Value"), SettingSpec.flag(YES, true, "Yes"), ANY_ITEM,
                    NETWORK_LABEL),
            1, 0, false);

    static {
        describe(PARAMETER,
                "A named input of this rule with a default value. Copies of the rule with their own values, and other rules running it, can fill it.",
                "the {kind} parameter {name}");
        LogicLang.add("node.run_rule.each_sentence", "run rule {rule} for it");
    }

    // Load shedding (M7L2 row 21). Ids are saved like the ones above.

    /**
     * Sets the power priority (1 to 5) of the labelled devices load shedding can pause, when "when" fires; needs the
     * owner's access to each device, like every action.
     */
    public static final NodeType SET_POWER_PRIORITY = register("set_power_priority", "Set power priority",
            NodeCategory.ACT, Op.SET_POWER_PRIORITY,
            List.of(IN_DO, Port.optional(PRIORITY, NUMBER, "Priority"), IN_LABEL), List.of(),
            List.of(DEVICE_LABEL, SettingSpec.number(PRIORITY, 1, 5, 3, "Priority")), 2, 0, false);

    static {
        describe(SET_POWER_PRIORITY,
                "Sets the power priority of labelled devices: 1 essential (never paused) to 5 optional (paused first).",
                "set the power priority of {label} to {priority}");
    }

    /**
     * Saved as the type's id, resolved through Lib's {@link LogicRegistry} ({@link #byId}). An unknown bare id fails to
     * decode. A namespaced id ({@code namespace:path}) Storage cannot run, because no script registers it now or it is
     * another mod's node, decodes to a stand-in ({@link ScriptNodes#missing}), so the graph is kept.
     */
    public static final Codec<NodeType> CODEC = Codec.STRING
            .comapFlatMap(id -> byId(id).or(() -> ScriptNodes.missing(id)).map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "Unknown node type " + id)), NodeType::id);

    private NodeTypes() {
    }

    private static NodeType register(String id, String english, NodeCategory category, Op op, List<Port> inputs,
            List<Port> outputs, List<SettingSpec> settings, int cost, int memory, boolean breaksLoops) {
        NodeType type = new NodeType(id, english, category, op, inputs, outputs, settings, cost, memory, breaksLoops,
                COMMON.contains(id));
        // Lib's registry checks the id and refuses a second registration or one after its freeze.
        LogicRegistry.register(apiType(type));
        BY_ID.put(id, type);
        return type;
    }

    /**
     * {@code type} as Lib's logic api describes it: a type Storage's evaluator runs (a built-in one with a bare id, or
     * a pack script type), so without a behaviour, owned by Storage.
     */
    static LogicNodeType apiType(NodeType type) {
        LogicNodeType.Builder builder = LogicNodeType.builder(LogicLang.CORE_NAMESPACE, type.id())
                .category(LogicCategory.valueOf(type.category().name())).cost(type.cost()).memory(type.memory())
                .actionPoints(type.actionPoints()).breaksLoops(type.breaksLoops()).common(type.common())
                .langPrefix(LogicLang.PREFIX).nameKey(type.nameKey()).ports(portShape(type));
        for (Port port : type.inputs()) {
            builder.input(apiPort(port));
        }
        for (Port port : type.declaredOutputs()) {
            builder.output(apiPort(port));
        }
        for (SettingSpec spec : type.settings()) {
            builder.setting(apiSetting(spec));
        }
        return builder.build();
    }

    private static LogicSetting apiSetting(SettingSpec spec) {
        return new LogicSetting(spec.name(), LogicSettingKind.valueOf(spec.kind().name()), spec.min(), spec.max(),
                spec.defaultValue(), spec.choices(), spec.required(), spec.nameKey());
    }

    /** How {@link NodeType#inputs(NodeSettings)} and {@code outputs} pick ports, for the api type. */
    private static PortShape portShape(NodeType type) {
        return switch (type.op()) {
            case SEQUENCE -> PortShape.leading(Sequences.STEPS, Sequences::inputCount, Sequences::outputCount);
            case CONSTANT, PARAMETER -> PortShape.chosenOutput(KIND);
            default -> PortShape.ALL;
        };
    }

    /** {@code settings} of a node of {@code type} as the api's {@link PortShape}s read them. */
    static NodeSettingsView settingsView(NodeType type, NodeSettings<?> settings) {
        return new NodeSettingsView() {
            @Override
            public long number(String name) {
                return type.setting(name).map(spec -> spec.clamp(settings.number(name).orElse(spec.defaultValue())))
                        .orElse(0L);
            }

            @Override
            public String text(String name) {
                return settings.text(name).orElse("");
            }

            @Override
            public boolean isSet(String name) {
                return settings.values().containsKey(name);
            }
        };
    }

    private static LogicPort apiPort(Port port) {
        return new LogicPort(port.name(), LogicPortType.valueOf(port.type().name()), port.required(), port.fallback(),
                port.nameKey());
    }

    /** A task node's board: the team's (as the screens' default) or the network's. */
    public static SettingSpec taskScope() {
        return SettingSpec.choice(BOARD_SCOPE, "Board of", "team", "The team", "network", "This network");
    }

    private static void describe(NodeType type, String description, String sentence) {
        LogicLang.add("node." + type.id() + ".desc", description);
        LogicLang.add("node." + type.id() + ".sentence", sentence);
    }

    /** Reset, then per step "go on when" and "go to this step while" ({@link Sequences}). */
    private static List<Port> sequenceInputs() {
        List<Port> ports = new ArrayList<>(Sequences.inputCount(Sequences.MAX_STEPS));
        ports.add(Port.optional(Sequences.RESET, EVENT, "Reset"));
        for (int k = 1; k <= Sequences.MAX_STEPS; k++) {
            ports.add(Port.optional(Sequences.next(k), YES_NO, "Step " + k + ": go on when"));
            ports.add(Port.optional(Sequences.go(k), YES_NO, "Go to step " + k + " while"));
        }
        return ports;
    }

    /** The step, "time ran out", then per step "entered". */
    private static List<Port> sequenceOutputs() {
        List<Port> ports = new ArrayList<>(Sequences.outputCount(Sequences.MAX_STEPS));
        ports.add(Port.output(Sequences.STEP, NUMBER, "Step"));
        ports.add(Port.output(Sequences.TIME_UP, EVENT, "Time ran out"));
        for (int k = 1; k <= Sequences.MAX_STEPS; k++) {
            ports.add(Port.output(Sequences.entered(k), EVENT, "Entered step " + k));
        }
        return ports;
    }

    /** The step count, then per step its name and time limit. */
    private static List<SettingSpec> sequenceSettings() {
        List<SettingSpec> settings = new ArrayList<>(1 + 2 * Sequences.MAX_STEPS);
        settings.add(SettingSpec.number(Sequences.STEPS, Sequences.MIN_STEPS, Sequences.MAX_STEPS,
                Sequences.DEFAULT_STEPS, "Steps"));
        for (int k = 1; k <= Sequences.MAX_STEPS; k++) {
            settings.add(SettingSpec.text(Sequences.name(k), false, "Step " + k + " name"));
            settings.add(SettingSpec.number(Sequences.timeout(k), 0, Sequences.MAX_SECONDS, 0,
                    "Step " + k + ": go on after (seconds, 0: no limit)"));
        }
        return settings;
    }

    /** The source, its tag and label, the list's size, then each list item ({@link ForEach}). */
    private static List<SettingSpec> forEachSettings() {
        List<SettingSpec> settings = new ArrayList<>(4 + ForEach.MAX_LIST);
        settings.add(SettingSpec.choice(ForEach.SOURCE, "Go through", "tag", "A tag", "list", "A list", "stock_keeper",
                "A stock keeper's rules"));
        settings.add(SettingSpec.tag(TAG, false, "Tag"));
        settings.add(SettingSpec.label(LABEL_NAME, false, "Label"));
        settings.add(
                SettingSpec.number(ForEach.LIST_SIZE, 1, ForEach.MAX_LIST, ForEach.DEFAULT_LIST, "Items in the list"));
        for (int k = 1; k <= ForEach.MAX_LIST; k++) {
            settings.add(SettingSpec.item(ForEach.item(k), false, "Item " + k));
        }
        return settings;
    }

    /**
     * The sentence of a node whose item input a crafting-job-failed node's "missing item" feeds: "craft {amount} of the
     * missing item"; empty for types that cannot take it ({@link #takesMissingItem}).
     */
    public static <K> Optional<String> missingSentenceKey(NodeType type, NodeSettings<K> settings) {
        if (!takesMissingItem(type)) {
            return Optional.empty();
        }
        if (type.op() == Op.BEHAVIOUR) {
            return type.hints().missingSentence().apply(settings);
        }
        String suffix = "";
        if (type == MOVE_TO_POOL && settings.text(IDLE_VALUE).filter(text -> !text.isBlank()).isEmpty()) {
            suffix = "_any";
        }
        return Optional.of(LogicLang.PREFIX + "node." + type.id() + ".missing" + suffix + "_sentence");
    }

    /**
     * Whether a node of {@code type} can take the item another node's item output carries while the rule runs (a
     * crafting-job-failed node's "missing item") into its item input: it reads or acts on that item only while it runs,
     * with no watch and no memory of the item. A behaviour type says so in its {@link NodeHints}.
     */
    public static boolean takesMissingItem(NodeType type) {
        return type.hints().takesRuntimeItem() || type == REQUEST_CRAFT || type == MOVE_ITEMS || type == MOVE_TO_POOL
                || type == CANCEL_CRAFT;
    }

    /**
     * The sentence of a node whose item input a For each's "item" output feeds ({@link ForEach}), which names the item
     * "it": "its count", "craft {amount} of it"; empty for types without one.
     */
    public static <K> Optional<String> eachSentenceKey(NodeType type, NodeSettings<K> settings) {
        if (type.op() == Op.BEHAVIOUR) {
            return type.hints().eachSentence().apply(settings);
        }
        if (type == MOVE_TO_POOL && settings.text(IDLE_VALUE).filter(text -> !text.isBlank()).isEmpty()) {
            return Optional.of(LogicLang.PREFIX + "node.move_to_pool.each_any_sentence");
        }
        if (type == REQUEST_CRAFT || type == MOVE_ITEMS || type == MOVE_TO_POOL || type == CANCEL_CRAFT
                || type == RUN_RULE) {
            return Optional.of(LogicLang.PREFIX + "node." + type.id() + ".each_sentence");
        }
        return Optional.empty();
    }

    /** The value of a pool member's machine (a sensor value id) that says it is idle; the pool event needs one. */
    public static SettingSpec idleValue(boolean required) {
        return SettingSpec.text(IDLE_VALUE, required, "Idle value");
    }

    public static SettingSpec idleWhen() {
        return SettingSpec.choice(IDLE_WHEN, "Idle while it is", "equal_to", "Equal to", "below", "Below", "above",
                "Above");
    }

    public static SettingSpec idleLimit() {
        return SettingSpec.number(IDLE_LIMIT, -Pools.MAX_IDLE_LIMIT, Pools.MAX_IDLE_LIMIT, 0, "Idle limit");
    }

    private static SettingSpec channelSetting() {
        String[] choices = new String[2 + 2 * CHANNEL_COLOURS.length];
        choices[0] = "none";
        choices[1] = "None (use the label)";
        for (int i = 0; i < CHANNEL_COLOURS.length; i++) {
            choices[2 + 2 * i] = CHANNEL_COLOURS[i];
            choices[3 + 2 * i] = CHANNEL_ENGLISH[i];
            CHANNEL_PHRASES[i] = LogicLang.shared("channel." + CHANNEL_COLOURS[i],
                    "the " + CHANNEL_ENGLISH[i].toLowerCase(Locale.ROOT) + " channel");
        }
        return SettingSpec.choice(CHANNEL, "Channel", choices);
    }

    /**
     * The network redstone channel (0 white to 15 black) a node of {@code type} with {@code settings} uses instead of
     * its label, or -1 when it uses the label (no channel set, or a type without the setting).
     */
    public static <K> int channel(NodeType type, NodeSettings<K> settings) {
        Optional<SettingSpec> spec = type.setting(CHANNEL);
        if (spec.isEmpty()) {
            return -1;
        }
        return spec.get().choiceIndex(settings.text(CHANNEL).orElse("")) - 1;
    }

    /**
     * The sentence template of a node: the type's own ({@link NodeType#sentenceKey()}), or for a redstone node set to a
     * network channel, its channel sentence ("set {label} to {strength} while {on}", with {@code {label}} filled in as
     * "the red channel").
     */
    public static <K> String sentenceKey(NodeType type, NodeSettings<K> settings) {
        if (type == REQUEST_CRAFT && settings.text(NETWORK).filter(text -> !text.isBlank()).isPresent()) {
            // A craft on another network (M7L2 row 13) names it.
            return LogicLang.PREFIX + "node.request_craft.network_sentence";
        }
        if (type == MOVE_TO_POOL && settings.text(IDLE_VALUE).filter(text -> !text.isBlank()).isEmpty()) {
            return LogicLang.PREFIX + "node." + type.id() + ".any_sentence";
        }
        if (type.op() == Op.BEHAVIOUR) {
            return type.hints().sentence().apply(settings).orElse(type.sentenceKey());
        }
        return channel(type, settings) >= 0 ? channelSentenceKey(type) : type.sentenceKey();
    }

    private static String channelSentenceKey(NodeType type) {
        return LogicLang.PREFIX + "node." + type.id() + ".channel_sentence";
    }

    /** The lang key of "the red channel" for channel {@code channel} (0 to 15). */
    public static String channelPhraseKey(int channel) {
        return CHANNEL_PHRASES[Math.clamp(channel, 0, CHANNEL_PHRASES.length - 1)];
    }

    /** The choice id that selects channel {@code channel} (0 to 15) in a node's channel setting. */
    public static String channelId(int channel) {
        return CHANNEL_COLOURS[Math.clamp(channel, 0, CHANNEL_COLOURS.length - 1)];
    }

    /**
     * Loads the registry, which registers every built-in type with Lib's {@link LogicRegistry}. Storage calls it during
     * mod construction, before Lib's common setup freezes that registry, before the startup scripts close
     * {@link ScriptNodes} (whose checks load this class too) and before any world loads a saved graph.
     */
    public static void init() {
    }

    /**
     * Every node type in palette order: the core's, then the behaviour types in registration order (Storage's network
     * nodes, other mods' nodes), then the pack's script types.
     */
    public static List<NodeType> all() {
        List<NodeType> all = new ArrayList<>(BY_ID.values());
        for (LogicNodeType type : LogicRegistry.nodes()) {
            if (type.behaviour().isPresent()) {
                all.add(hosted(type));
            }
        }
        all.addAll(ScriptNodes.all());
        return Collections.unmodifiableList(all);
    }

    /**
     * The type {@code id} as the engine runs it: one of the core's, a behaviour type registered through Lib's
     * {@link LogicRegistry}, or a script's ({@link ScriptNodes}). An id the registry lacks is no type (empty).
     */
    public static Optional<NodeType> byId(String id) {
        Optional<LogicNodeType> registered = LogicRegistry.node(id);
        if (registered.isEmpty()) {
            return Optional.empty();
        }
        NodeType type = BY_ID.get(id);
        if (type != null) {
            return Optional.of(type);
        }
        return registered.get().behaviour().isPresent() ? Optional.of(hosted(registered.get())) : ScriptNodes.byId(id);
    }

    /** The engine's type for behaviour type {@code type}, made once with the hints its host gave. */
    private static NodeType hosted(LogicNodeType type) {
        return HOSTED.computeIfAbsent(type.id(), id -> new NodeType(type, HINTS.getOrDefault(id, NodeHints.NONE)));
    }

    /**
     * Registers behaviour type {@code type} through Lib's logic api ({@link LogicRegistry#register(LogicNodeType)}),
     * with {@code hints} for the compiler, cards and editor, and returns the engine's type for it. For the mod that
     * hosts the logic blocks (Storage's network nodes); during mod construction, like any registration.
     */
    public static NodeType registerHosted(LogicNodeType type, NodeHints hints) {
        if (type.behaviour().isEmpty()) {
            throw new IllegalArgumentException("Node type " + type.id() + " has no behaviour");
        }
        HINTS.put(type.id(), hints);
        LogicRegistry.register(type);
        return hosted(type);
    }

    /**
     * A behaviour type of the host mod with the core's lang conventions: {@code english} names it under
     * {@link LogicLang#PREFIX}, its ports and settings are the engine's own ({@link Port}, {@link SettingSpec}, which
     * declare their English), owned by {@link LogicLang#CORE_NAMESPACE}. Registers it like
     * {@link #registerHosted(LogicNodeType, NodeHints)}.
     */
    public static NodeType registerHosted(String id, String english, NodeCategory category, List<Port> inputs,
            List<Port> outputs, List<SettingSpec> settings, int cost, int memory, boolean common,
            List<LogicWatch> watches, NodeBehaviour behaviour, NodeHints hints) {
        LogicNodeType.Builder builder = LogicNodeType.builder(LogicLang.CORE_NAMESPACE, id)
                .category(LogicCategory.valueOf(category.name())).cost(cost).memory(memory).common(common)
                .langPrefix(LogicLang.PREFIX).nameKey(LogicLang.add("node." + id, english)).behaviour(behaviour);
        for (Port port : inputs) {
            builder.input(apiPort(port));
        }
        for (Port port : outputs) {
            builder.output(apiPort(port));
        }
        for (SettingSpec spec : settings) {
            builder.setting(apiSetting(spec));
        }
        for (LogicWatch watch : watches) {
            builder.watch(watch);
        }
        return registerHosted(builder.build(), hints);
    }

    /** Hover description and card sentence of a type registered with {@link #registerHosted}. */
    public static void describeHosted(NodeType type, String description, String sentence) {
        describe(type, description, sentence);
    }

    /** Whether {@code id} is one of Storage's own types. */
    static boolean builtIn(String id) {
        return BY_ID.containsKey(id);
    }
}
