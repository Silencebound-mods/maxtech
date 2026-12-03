package dev.silencebound.maxtech.storage.logic.nodes;

import static dev.silencebound.maxtech.lib.logic.NodeTypes.ANY_ITEM;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.DEVICE_LABEL;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.IN_DO;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.IN_ITEM;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.IN_LABEL;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.ITEM_NAME;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.ITEM_SETTING;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.LABEL_NAME;
import static dev.silencebound.maxtech.lib.logic.PortType.EVENT;
import static dev.silencebound.maxtech.lib.logic.PortType.LABEL;
import static dev.silencebound.maxtech.lib.logic.PortType.NUMBER;
import static dev.silencebound.maxtech.lib.logic.PortType.YES_NO;

import dev.silencebound.maxtech.lib.api.logic.LogicServices;
import dev.silencebound.maxtech.lib.api.logic.NodeAction;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.api.logic.NodeSettingsView;
import dev.silencebound.maxtech.lib.logic.ActingNode;
import dev.silencebound.maxtech.lib.logic.Checks;
import dev.silencebound.maxtech.lib.logic.GraphError;
import dev.silencebound.maxtech.lib.logic.HostedNode;
import dev.silencebound.maxtech.lib.logic.LogicEvaluator;
import dev.silencebound.maxtech.lib.logic.LogicLang;
import dev.silencebound.maxtech.lib.logic.NetworkRef;
import dev.silencebound.maxtech.lib.logic.NodeCategory;
import dev.silencebound.maxtech.lib.logic.NodeHints;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.SettingSpec;
import dev.silencebound.maxtech.storage.display.task.TaskNames;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Storage's logic actions: devices on or off, priorities, crafting, item moves, machine pools, notices, displays, port
 * filters, stock keepers and task boards. Each is a behaviour registered through Lib's logic api under its bare id,
 * which saved rules name; ids, ports, settings, memory, costs and lang keys are those the rules were saved with. A node
 * asks for its action with {@link NodeContext#act}; the engine keeps the run's actions (an equal one-shot action once,
 * a setting asked again in the first one's place, so the last value wins) and hands them to the Logic Controller after
 * a run without error, which carries them out through its {@link ActionHost} with every access check, or only records
 * them while the rule simulates.
 */
public final class StorageActions {
    // Setting and input names of the actions, as saved rules name them.
    public static final String AMOUNT = "amount";
    public static final String PRIORITY = "priority";
    public static final String FROM = "from";
    public static final String TO = "to";
    /** A request craft's network (M7L2 row 13): {@code @name} crafts on another network, empty on its own. */
    public static final String NETWORK = "network";
    public static final String TEXT = "text";
    public static final String LOG = "log";
    public static final String TOAST = "toast";
    public static final String CHAT = "chat";
    public static final String DISPLAYS = "displays";
    public static final String SLOT = "slot";
    public static final String PORT_MODE = "port_mode";
    public static final String SCOPE = "scope";
    public static final String FIELD = "field";
    public static final String STRATEGY = "strategy";
    public static final String DONE = "done";
    /** Most a priority setting can be, either way. */
    public static final long MAX_PRIORITY = Integer.MAX_VALUE;
    /** In a notice's text: the name of the missing item of a crafting job that failed in this run. */
    public static final String ITEM_PLACEHOLDER = "{item}";

    private static final long MAX = SettingSpec.MAX_NUMBER;
    private static final String ON = "on";
    private static final String DO = "do";
    private static final SettingSpec SLOT_SPEC = SettingSpec.number(SLOT, 0, 9, 1, "Filter slot (0: none)");
    private static final SettingSpec PORT_MODE_SPEC = SettingSpec.choice(PORT_MODE, "Port mode", "keep", "Keep it",
            "import", "Import", "export", "Export");
    private static final SettingSpec STRATEGY_SPEC = SettingSpec.choice(STRATEGY, "Strategy", "first_idle",
            "First idle", "round_robin", "Round robin", "least_full", "Least full", "spread_evenly", "Spread evenly");
    private static final SettingSpec FIELD_SPEC = SettingSpec.choice(FIELD, "Which amount", "keep_amount", "Keep",
            "restart_below", "Restart below", "batch_size", "Batch");

    // Card phrases of the switch actions with their checks inline (moved here from the core's cards).
    private static final String SWITCH_WHILE = LogicLang.add("card.switch_while",
            "switch %s on while %s, otherwise off");
    private static final String SWITCH_LIFTED = LogicLang.add("card.switch_lifted", "switch %s on, otherwise off");
    private static final String WHILE_SWITCH = LogicLang.add("card.sequence.switch", "switch %s on");
    private static final String STOCK_SWITCH_WHILE = LogicLang.add("card.stock_switch_while",
            "switch the stock rule for %s in %s on while %s, otherwise off");
    private static final String STOCK_SWITCH_LIFTED = LogicLang.add("card.stock_switch_lifted",
            "switch the stock rule for %s in %s on, otherwise off");
    private static final String WHILE_STOCK = LogicLang.add("card.sequence.stock",
            "switch the stock rule for %s in %s on");
    // Compiler problems of the actions.
    private static final String MOVE_NOWHERE = LogicLang.MOVE_NOWHERE;
    private static final String FILTER_NOTHING = LogicLang.FILTER_NOTHING;

    public static final NodeType DEVICE_SWITCH = register("device_switch", "Switch device", 2, 2, 1, true,
            List.of(Port.required(ON, YES_NO, "On"), IN_LABEL), List.of(DEVICE_LABEL), StorageActions::switchDevice,
            NodeHints.NONE.reachingNetworks().keepingNoMemory().switchingDevices().withSwitching(
                    new NodeHints.Switching(SWITCH_WHILE, SWITCH_LIFTED, WHILE_SWITCH, List.of(LABEL_NAME))));
    public static final NodeType SET_PRIORITY = register("set_priority", "Set priority", 2, 1, 0, false,
            List.of(IN_DO, Port.optional(PRIORITY, NUMBER, "Priority"), IN_LABEL),
            List.of(DEVICE_LABEL, SettingSpec.number(PRIORITY, -MAX_PRIORITY, MAX_PRIORITY, 0, "Priority")),
            context -> {
                if (context.fired(DO)) {
                    context.act(new SetPriority(context.label(LABEL_NAME),
                            Math.clamp(context.number(PRIORITY), -MAX_PRIORITY, MAX_PRIORITY)));
                }
            }, NodeHints.NONE.reachingNetworks());
    public static final NodeType REQUEST_CRAFT = register("request_craft", "Request craft", 2, 4, 0, true,
            List.of(IN_DO, IN_ITEM, Port.optional(AMOUNT, NUMBER, "Amount")), List.of(ITEM_SETTING,
                    SettingSpec.number(AMOUNT, 1, MAX, 1, "Amount"), SettingSpec.label(NETWORK, false, "Network")),
            StorageActions::requestCraft,
            NodeHints.NONE.reachingNetworks().takingRuntimeItem().fittingBranches().withLabels(NETWORK)
                    .readingFor(LogicEvaluator.READ_COST).withNetworkCheck(StorageActions::craftNetwork)
                    .withSentence(settings -> blank(settings, NETWORK)
                            ? Optional.empty()
                            // A craft on another network (M7L2 row 13) names it.
                            : Optional.of(key("node.request_craft.network_sentence")))
                    .withEachSentence(settings -> Optional.of(key("node.request_craft.each_sentence")))
                    .withMissingSentence(settings -> Optional.of(key("node.request_craft.missing_sentence"))));
    /** Moves between the network's storage and labelled devices; an empty label is the network's storage. */
    public static final NodeType MOVE_ITEMS = register("move_items", "Move items", 4, 12, 0, true,
            List.of(IN_DO, IN_ITEM, Port.optional(AMOUNT, NUMBER, "Amount"), Port.optional(FROM, LABEL, "From"),
                    Port.optional(TO, LABEL, "To")),
            List.of(ITEM_SETTING, SettingSpec.label(FROM, false, "From"), SettingSpec.label(TO, false, "To"),
                    SettingSpec.number(AMOUNT, 1, MAX, 64, "Amount")),
            context -> {
                if (context.fired(DO)) {
                    context.act(new MoveItems(item(context), context.label(FROM), context.label(TO),
                            Math.clamp(context.number(AMOUNT), 1, MAX)));
                }
            },
            NodeHints.NONE.reachingNetworks().takingRuntimeItem().fittingBranches().withLabels(FROM, TO)
                    .withInputCheck(StorageActions::moveSides).withNetworkCheck(StorageActions::moveNetworks)
                    .withEachSentence(settings -> Optional.of(key("node.move_items.each_sentence")))
                    .withMissingSentence(settings -> Optional.of(key("node.move_items.missing_sentence"))));
    /** A notice's text and channels are its settings alone, so its one action is made when the rule compiles. */
    public static final NodeType NOTIFY = register("notify", "Notify", 2, 1, 0, true, List.of(IN_DO),
            List.of(SettingSpec.text(TEXT, true, "Message"), SettingSpec.flag(LOG, true, "Network log"),
                    SettingSpec.flag(TOAST, true, "Team toast"), SettingSpec.flag(CHAT, false, "Team chat"),
                    SettingSpec.flag(DISPLAYS, false, "Bound displays")),
            new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    int channels = settings.number(LOG) != 0 ? ActionHost.CHANNEL_LOG : 0;
                    channels |= settings.number(TOAST) != 0 ? ActionHost.CHANNEL_TOAST : 0;
                    channels |= settings.number(CHAT) != 0 ? ActionHost.CHANNEL_CHAT : 0;
                    channels |= settings.number(DISPLAYS) != 0 ? ActionHost.CHANNEL_DISPLAYS : 0;
                    return new Notify(settings.text(TEXT).strip(), channels);
                }

                @Override
                public void evaluate(NodeContext context) {
                    if (context.fired(DO) && context.prepared() instanceof Notify notice) {
                        context.act(notice);
                    }
                }
            }, NodeHints.NONE.fittingBranches());
    /**
     * Cancels the waiting and running crafting jobs for an item on the network, or only those this graph requested
     * (tracked while the controller is loaded). Through the job queue's cancel, which gives back what a job holds; jobs
     * the controller's owner may not cancel are left alone.
     */
    public static final NodeType CANCEL_CRAFT = register("cancel_craft", "Cancel craft", 2, 1, 0, false,
            List.of(IN_DO, IN_ITEM),
            List.of(ITEM_SETTING,
                    SettingSpec.choice(SCOPE, "Which jobs", "all", "Every job for it", "own", "Only this graph's")),
            new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    return "own".equals(settings.text(SCOPE));
                }

                @Override
                public void evaluate(NodeContext context) {
                    Object item = item(context);
                    if (context.fired(DO) && item != null) {
                        context.act(new CancelCraft(item, Boolean.TRUE.equals(context.prepared())));
                    }
                }
            },
            NodeHints.NONE.takingRuntimeItem().fittingBranches()
                    .withEachSentence(settings -> Optional.of(key("node.cancel_craft.each_sentence")))
                    .withMissingSentence(settings -> Optional.of(key("node.cancel_craft.missing_sentence"))));
    /**
     * Shows a text on the labelled display panels and display parts, as their text source; {@code {a}} and {@code {b}}
     * in it show the inputs. Writes when "when" fires, or, unwired, whenever a or b changes. The controller writes one
     * display at most once per {@code logic.displayWriteTicks}; a later text waits for that and is then shown.
     */
    public static final NodeType WRITE_DISPLAY = register("write_display", "Write to display", 2, 2, 0, false,
            List.of(Port.optional(DO, EVENT, "When"), Port.optional("a", NUMBER, "A"), Port.optional("b", NUMBER, "B"),
                    IN_LABEL),
            List.of(DEVICE_LABEL, SettingSpec.text(TEXT, true, "Message"), SettingSpec.number("a", -MAX, MAX, 0, "A"),
                    SettingSpec.number("b", -MAX, MAX, 0, "B")),
            new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    return settings.text(TEXT).strip();
                }

                @Override
                public void evaluate(NodeContext context) {
                    // Unwired "when": the node runs when a or b changed (or on a recheck), so it writes then.
                    if (!context.isWired(DO) || context.fired(DO)) {
                        context.act(new WriteDisplay(context.label(LABEL_NAME), (String) context.prepared(),
                                context.number("a"), context.number("b")));
                    }
                }
            }, NodeHints.NONE.reachingNetworks());
    /**
     * Sets one filter slot of the labelled ports to an item (empty clears it) and, or, switches their mode between
     * import and export, as a player's edit would, saved with the port. Only for an owner allowed to change the port.
     */
    public static final NodeType SET_FILTER = register("set_filter", "Set port filter", 2, 2, 0, false,
            List.of(IN_DO, IN_ITEM, IN_LABEL), List.of(DEVICE_LABEL, SLOT_SPEC, ANY_ITEM, PORT_MODE_SPEC),
            new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    return new FilterChange((int) settings.number(SLOT),
                            Math.max(0, PORT_MODE_SPEC.choiceIndex(settings.text(PORT_MODE))));
                }

                @Override
                public void evaluate(NodeContext context) {
                    if (context.fired(DO) && context.prepared() instanceof FilterChange change) {
                        context.act(
                                new SetFilter(context.label(LABEL_NAME), item(context), change.slot, change.portMode));
                    }
                }
            }, NodeHints.NONE.reachingNetworks().withInputCheck(StorageActions::filterSomething)
                    // The item goes into the filter slot; with no slot picked there is nowhere for it.
                    .withSettingShown((name, settings) -> !name.equals(ITEM_NAME) || slot(settings) != 0));
    /**
     * Ticks a task on a task board or opens it again (M7C item 15), as a player's right-click would; writes when "when"
     * fires, or, unwired, whenever "done" changes.
     */
    public static final NodeType SET_TASK = register("set_task", "Set task", 2, 1, 0, false,
            List.of(Port.optional(DO, EVENT, "When"), Port.optional(DONE, YES_NO, 1, "Done")),
            List.of(SettingSpec.text(TaskNames.BOARD, false, "Board"), SettingSpec.text(TaskNames.TASK, true, "Task"),
                    TaskNames.scopeSetting()),
            new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    String name = TaskNames.logicName("network".equals(settings.text(TaskNames.BOARD_SCOPE)),
                            settings.text(TaskNames.BOARD), settings.text(TaskNames.TASK));
                    return new SetTask[]{new SetTask(name, false), new SetTask(name, true)};
                }

                @Override
                public void evaluate(NodeContext context) {
                    // As a shared variable's setter: unwired "when" writes whenever "done" changed.
                    if ((!context.isWired(DO) || context.fired(DO)) && context.prepared() instanceof SetTask[] both) {
                        context.act(both[context.yes(DONE) ? 1 : 0]);
                    }
                }
            }, NodeHints.NONE);

    // Logic controls the Stock Keeper (M7L2 row 15).

    /**
     * Switches a labelled stock keeper's rule for the item (every rule when empty) on or off, as its screen's button
     * does. A switched-off rule requests nothing; a job it has out keeps running.
     */
    public static final NodeType STOCK_RULE_SWITCH = register("stock_rule_switch", "Switch stock rule", 2, 1, 1, false,
            List.of(Port.required(ON, YES_NO, "On"), IN_ITEM, IN_LABEL), List.of(DEVICE_LABEL, ANY_ITEM), context -> {
                long state = context.yes(ON) ? Checks.YES : Checks.NO;
                if (state != context.memory(0)) {
                    context.setMemory(0, state);
                    context.act(new StockSwitch(context.label(LABEL_NAME), item(context), state == Checks.YES));
                }
            }, NodeHints.NONE.keepingNoMemory().withSwitching(new NodeHints.Switching(STOCK_SWITCH_WHILE,
                    STOCK_SWITCH_LIFTED, WHILE_STOCK, List.of(ITEM_NAME, LABEL_NAME))));
    /**
     * Sets the keep amount, restart threshold or batch of a labelled stock keeper's rule for the item, clamped as the
     * keeper's screen clamps it. Sets it when "when" fires, or, unwired, whenever the amount changes. Only an existing
     * rule changes.
     */
    public static final NodeType STOCK_RULE_SET = register("stock_rule_set", "Set stock amount", 2, 1, 0, false,
            List.of(Port.optional(DO, EVENT, "When"), Port.optional(AMOUNT, NUMBER, "Amount"), IN_ITEM, IN_LABEL),
            List.of(DEVICE_LABEL, ITEM_SETTING, FIELD_SPEC, SettingSpec.number(AMOUNT, 0, MAX, 64, "Amount")),
            new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    return Math.max(0, FIELD_SPEC.choiceIndex(settings.text(FIELD)));
                }

                @Override
                public void evaluate(NodeContext context) {
                    // Unwired "when": the node runs when its amount changed (or on a recheck), so it sets it then.
                    if ((!context.isWired(DO) || context.fired(DO)) && context.prepared() instanceof Integer field) {
                        context.act(new StockSet(context.label(LABEL_NAME), item(context), field,
                                Math.max(0, context.number(AMOUNT))));
                    }
                }
            }, NodeHints.NONE);

    // Machine pools (M7L2 row 17). A member is idle while the sensor value named in "idle_value" on its machine meets
    // "idle_when" and "idle_limit"; with no value named every member counts as idle.

    /**
     * Sends items from the network's storage to the idle members of a machine pool (the ports and interfaces with the
     * label) by a strategy: the first idle one, round robin (the turn is saved), the least full, or spread evenly. A
     * member that takes less leaves the rest for the next; members the owner may not change are skipped.
     */
    public static final NodeType MOVE_TO_POOL = register("move_to_pool", "Send to pool", 4, 13, 1, false,
            List.of(IN_DO, Port.optional(AMOUNT, NUMBER, "Amount"), IN_ITEM, IN_LABEL),
            List.of(STRATEGY_SPEC, DEVICE_LABEL, ITEM_SETTING, SettingSpec.number(AMOUNT, 1, MAX, 16, "Amount"),
                    Pools.idleValue(false), Pools.idleWhen(), Pools.idleLimit()),
            new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    return new PoolSettings(Math.max(0, STRATEGY_SPEC.choiceIndex(settings.text(STRATEGY))),
                            settings.text(Pools.IDLE_VALUE).strip(), Pools.idleCondition(settings));
                }

                @Override
                public void evaluate(NodeContext context) {
                    if (context.fired(DO) && context.prepared() instanceof PoolSettings pool) {
                        context.act(new PoolSend(item(context), context.label(LABEL_NAME),
                                Math.clamp(context.number(AMOUNT), 1, MAX), pool.strategy, pool.idleValue, pool.idle));
                    }
                }
            },
            // The pool's turn is saved, so a round robin goes on where it was after a load.
            NodeHints.NONE.takingRuntimeItem().fittingBranches()
                    .withSentence(settings -> Pools.noIdleValue(settings)
                            ? Optional.of(key("node.move_to_pool.any_sentence"))
                            : Optional.empty())
                    .withEachSentence(settings -> Optional.of(
                            key("node.move_to_pool.each" + (Pools.noIdleValue(settings) ? "_any" : "") + "_sentence")))
                    .withMissingSentence(settings -> Optional.of(key(
                            "node.move_to_pool.missing" + (Pools.noIdleValue(settings) ? "_any" : "") + "_sentence")))
                    // The idle condition applies only once a sensor value says what idle is.
                    .withSettingShown(
                            (name, settings) -> !(name.equals(Pools.IDLE_WHEN) || name.equals(Pools.IDLE_LIMIT))
                                    || !Pools.noIdleValue(settings)));

    // Load shedding (M7L2 row 21).

    /**
     * Sets the power priority (1 to 5) of the labelled devices load shedding can pause, when "when" fires; needs the
     * owner's access to each device, like every action.
     */
    public static final NodeType SET_POWER_PRIORITY = register("set_power_priority", "Set power priority", 2, 1, 0,
            false, List.of(IN_DO, Port.optional(PRIORITY, NUMBER, "Priority"), IN_LABEL),
            List.of(DEVICE_LABEL, SettingSpec.number(PRIORITY, 1, 5, 3, "Priority")), context -> {
                if (context.fired(DO)) {
                    context.act(new SetPowerPriority(context.label(LABEL_NAME),
                            Math.clamp(context.number(PRIORITY), 1, 5)));
                }
            }, NodeHints.NONE.reachingNetworks());

    static {
        describe(DEVICE_SWITCH, "Switches labelled devices on or off.", "switch {label} on while {on}");
        describe(SET_PRIORITY, "Sets the storage priority of labelled devices.",
                "set the priority of {label} to {priority}");
        describe(REQUEST_CRAFT,
                "Asks the network (or another one, named as @name) to craft an item, once while a craft of it runs.",
                "craft {amount} {item}");
        LogicLang.add("node.request_craft.network_sentence", "craft {amount} {item} on {network}");
        describe(MOVE_ITEMS, "Moves items between the network's storage and labelled ports or interfaces.",
                "move {amount} {item} from {from} to {to}");
        describe(NOTIFY, "Posts a message to the network's log, the team or displays.", "notify \"{text}\"");
        describe(CANCEL_CRAFT, "Cancels crafting jobs for an item; what they hold goes back to storage.",
                "cancel the crafts of {item} ({scope})");
        describe(WRITE_DISPLAY, "Shows a text on labelled display panels; {a} and {b} in it show the inputs.",
                "show \"{text}\" on {label}");
        describe(SET_FILTER, "Sets a filter slot of labelled ports to an item, or switches them to import or export.",
                "set filter slot {slot} of {label} to {item}, port mode {port_mode}");
        describe(SET_TASK, "Ticks a task on a task board, or opens it again.", "set task {task} on board {board}");
        describe(STOCK_RULE_SWITCH, "Switches a labelled stock keeper's rule (or all of them) on or off.",
                "switch the stock rule for {item} in {label} on while {on}");
        describe(STOCK_RULE_SET, "Sets the keep, restart or batch amount of a labelled stock keeper's rule.",
                "set {field} of the stock rule for {item} in {label} to {amount}");
        describe(MOVE_TO_POOL, "Sends items to the idle machines of a pool: ports or interfaces sharing a label.",
                "send {amount} {item} to the idle members of {label} ({strategy}), idle while {idle_value} is {idle_when} {idle_limit}");
        describe(SET_POWER_PRIORITY,
                "Sets the power priority of labelled devices: 1 essential (never paused) to 5 optional (paused first).",
                "set the power priority of {label} to {priority}");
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
    }

    private StorageActions() {
    }

    /**
     * Registers Storage's action node types with Lib's logic api. Storage calls it right after
     * {@link StorageNodes#init()}, during mod construction, before Lib's common setup freezes the registry.
     */
    public static void init() {
    }

    private static NodeType register(String id, String english, int cost, int actionPoints, int memory, boolean common,
            List<Port> inputs, List<SettingSpec> settings, NodeBehaviour behaviour, NodeHints hints) {
        return NodeTypes.registerHosted(id, english, NodeCategory.ACT, inputs, List.of(), settings, cost, actionPoints,
                memory, common, List.of(), behaviour, hints);
    }

    private static void describe(NodeType type, String description, String sentence) {
        NodeTypes.describeHosted(type, description, sentence);
    }

    private static String key(String path) {
        return LogicLang.PREFIX + path;
    }

    private static boolean blank(NodeSettings<?> settings, String name) {
        return settings.text(name).filter(text -> !text.isBlank()).isEmpty();
    }

    private static long slot(NodeSettings<?> settings) {
        return SLOT_SPEC.clamp(settings.number(SLOT).orElse(SLOT_SPEC.defaultValue()));
    }

    /** The item the node's item input or setting names, as the graph holds it; null for none. */
    private static @Nullable Object item(NodeContext context) {
        return ((HostedNode) context).item(ITEM_NAME);
    }

    /** The controller's action service among {@code services}; null when the host offers none. */
    @SuppressWarnings("unchecked") // the host's actions take the items its graphs hold
    private static @Nullable ActionHost<Object> host(LogicServices services) {
        return services.service(ActionHost.class).orElse(null);
    }

    // Behaviours. They run on the server thread during a rule's run; one action record when they act.

    private static void switchDevice(NodeContext context) {
        long state = context.yes(ON) ? Checks.YES : Checks.NO;
        if (state != context.memory(0)) {
            context.setMemory(0, state);
            context.act(new SwitchDevice(context.label(LABEL_NAME), state == Checks.YES));
        }
    }

    /** A craft is asked once while one of the item runs; looking costs a read. */
    private static void requestCraft(NodeContext context) {
        Object item = item(context);
        if (!context.fired(DO) || item == null) {
            return;
        }
        ((HostedNode) context).charge(LogicEvaluator.READ_COST);
        String network = context.label(NETWORK);
        ActionHost<Object> jobs = host(context);
        if (jobs != null && jobs.craftRunning(item, network)) {
            context.explain(LogicLang.WHY_CRAFT_RUNNING, 0, 0);
            return;
        }
        context.act(new RequestCraft(item, network, Math.clamp(context.number(AMOUNT), 1, MAX)));
    }

    // Checks the compiler runs.

    /** A move needs a label on one side; an empty side is the network's storage. */
    private static void moveSides(NodeHints.Checked node, List<GraphError> errors) {
        if (!node.wired(FROM) && !node.wired(TO) && node.settings().text(FROM).orElse("").isEmpty()
                && node.settings().text(TO).orElse("").isEmpty()) {
            errors.add(new GraphError(node.id(), TO, MOVE_NOWHERE, ""));
        }
    }

    /** A move's two sides share one network (an empty side is the storage of the other side's network). */
    private static void moveNetworks(NodeHints.Checked node, List<GraphError> errors) {
        String from = node.label(FROM);
        String to = node.label(TO);
        String network = NetworkRef.network(from);
        String toNetwork = NetworkRef.network(to);
        if (!from.isEmpty() && !to.isEmpty() && !NetworkRef.key(network).equals(NetworkRef.key(toNetwork))) {
            errors.add(
                    new GraphError(node.id(), TO, LogicLang.NET_MOVE_SIDES, toNetwork.isEmpty() ? network : toNetwork));
        }
    }

    /** A request craft names only a network ({@code @name}), no device. */
    private static void craftNetwork(NodeHints.Checked node, List<GraphError> errors) {
        String label = node.label(NETWORK);
        String network = NetworkRef.network(label);
        if (network.isEmpty() ? !label.isEmpty() : !NetworkRef.device(label).isEmpty()) {
            errors.add(new GraphError(node.id(), NETWORK, LogicLang.NET_NETWORK_ONLY,
                    network.isEmpty() ? label : network));
        }
    }

    /** A filter node needs a slot or a port mode to change. */
    private static void filterSomething(NodeHints.Checked node, List<GraphError> errors) {
        if (slot(node.settings()) == 0 && PORT_MODE_SPEC.choiceIndex(node.settings().text(PORT_MODE).orElse("")) == 0) {
            errors.add(new GraphError(node.id(), SLOT, FILTER_NOTHING, ""));
        }
    }

    // What the behaviours prepare when the rule compiles.

    private record FilterChange(int slot, int portMode) {
    }

    private record PoolSettings(int strategy, String idleValue, long idle) {
    }

    // The actions. Settings (switch, priorities, displays, stock rules, tasks) replace an earlier one of the run with
    // the same target; one-shot work is kept once per target, whatever amount comes again.

    /** Storage's own actions, which the Logic Controller carries out and records itself, simulating or not. */
    public sealed interface StorageAction extends NodeAction {
    }

    record SwitchDevice(String label, boolean on) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.switchDevice(label, on);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof SwitchDevice that && label.equals(that.label);
        }
    }

    record SetPriority(String label, long priority) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.setPriority(label, priority);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof SetPriority that && label.equals(that.label);
        }
    }

    record SetPowerPriority(String label, long priority) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.setPowerPriority(label, priority);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof SetPowerPriority that && label.equals(that.label);
        }
    }

    /** One craft request per item and network in a run: a second one with another amount is the same work. */
    record RequestCraft(Object item, String network, long amount) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.requestCraft(item, amount, network);
            }
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof RequestCraft that && item.equals(that.item) && network.equals(that.network);
        }

        @Override
        public int hashCode() {
            return Objects.hash(item, network);
        }
    }

    /** One move per item and sides in a run. A move without an item (none wired in this run) moves nothing. */
    record MoveItems(@Nullable Object item, String from, String to, long amount) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            Object moved = item;
            if (host != null && moved != null) {
                host.moveItems(moved, from, to, amount);
            }
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof MoveItems that && Objects.equals(item, that.item) && from.equals(that.from)
                    && to.equals(that.to);
        }

        @Override
        public int hashCode() {
            return Objects.hash(item, from, to);
        }
    }

    /**
     * A notice; {@link StorageActions#ITEM_PLACEHOLDER} in its text names the run's missing item (a crafting-job-failed
     * node fired).
     */
    record Notify(String text, int channels) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host == null) {
                return;
            }
            String shown = text;
            if (text.contains(ITEM_PLACEHOLDER)) {
                ActingNode node = services.service(ActingNode.class).orElse(null);
                Object item = node == null ? null : node.runItem();
                if (item != null) {
                    shown = text.replace(ITEM_PLACEHOLDER, host.itemName(item));
                }
            }
            host.notify(shown, channels);
        }
    }

    record CancelCraft(Object item, boolean ownOnly) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.cancelCraft(item, ownOnly);
            }
        }
    }

    /** A display's text; the last one of a run for the label wins. */
    record WriteDisplay(String label, String text, long a, long b) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.writeDisplay(label, text, a, b);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof WriteDisplay that && label.equals(that.label);
        }
    }

    record SetFilter(String label, @Nullable Object item, int slot, int portMode) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.setFilter(label, item, slot, portMode);
            }
        }
    }

    record SetTask(String name, boolean done) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.setTask(name, done);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof SetTask that && name.equals(that.name);
        }
    }

    record StockSwitch(String label, @Nullable Object item, boolean on) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.switchStockRule(label, item, on);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof StockSwitch that && label.equals(that.label) && Objects.equals(item, that.item);
        }
    }

    /** A stock rule's amount; the last one of a run for the label, item and field wins. Needs an item. */
    record StockSet(String label, @Nullable Object item, int field, long amount) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            Object rule = item;
            if (host != null && rule != null) {
                host.setStockAmount(label, rule, field, amount);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof StockSet that && label.equals(that.label) && Objects.equals(item, that.item)
                    && field == that.field;
        }
    }

    /**
     * A pool send; the node's memory is whose turn round robin and spread evenly serve next, which the controller says
     * after the send. One per item and pool in a run.
     */
    record PoolSend(@Nullable Object item, String label, long amount, int strategy, String idleValue,
            long idle) implements StorageAction {
        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            ActingNode node = services.service(ActingNode.class).orElse(null);
            Object sent = item;
            if (host == null || node == null || sent == null) {
                return;
            }
            node.setMemory(0, host.sendToPool(sent, label, amount, strategy, idleValue, idle, node.memory(0)));
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof PoolSend that && Objects.equals(item, that.item) && label.equals(that.label)
                    && strategy == that.strategy && idleValue.equals(that.idleValue) && idle == that.idle;
        }

        @Override
        public int hashCode() {
            return Objects.hash(item, label, strategy, idleValue, idle);
        }
    }
}
