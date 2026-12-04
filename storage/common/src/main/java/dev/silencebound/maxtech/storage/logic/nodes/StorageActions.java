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
import dev.silencebound.maxtech.lib.logic.PortType;
import dev.silencebound.maxtech.lib.logic.SettingSpec;
import dev.silencebound.maxtech.storage.display.task.TaskNames;
import java.util.HashMap;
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
    private static final String SOUND = "sound";
    private static final String RADIUS = "radius";
    private static final String COOLDOWN = "cooldown";
    /** Most blocks an alert's sound and toast reach. */
    public static final long MAX_ALERT_RADIUS = 128;
    /** An alert waiting out its cooldown: the seconds left and the cooldown. */
    public static final String WHY_ALERT_COOLDOWN = LogicLang.add("why.alert_cooldown",
            "Not alerted: %s seconds of its %s second cooldown are left");
    /** A text input that replaces a message setting while wired (Lib 0.46 text wires). */
    private static final Port IN_TEXT = Port.optional(TEXT, PortType.TEXT, "Text");
    private static final SettingSpec SLOT_SPEC = SettingSpec.number(SLOT, 0, 9, 1, "Filter slot (0: none)");
    private static final SettingSpec PORT_MODE_SPEC = SettingSpec.choice(PORT_MODE, "Port mode", "keep", "Keep it",
            "import", "Import", "export", "Export");
    private static final SettingSpec STRATEGY_SPEC = SettingSpec.choice(STRATEGY, "Strategy", "first_idle",
            "First idle", "round_robin", "Round robin", "least_full", "Least full", "spread_evenly", "Spread evenly");
    private static final SettingSpec FIELD_SPEC = SettingSpec.choice(FIELD, "Which amount", "keep_amount", "Keep",
            "restart_below", "Restart below", "batch_size", "Batch");

    // Card phrases of the switch actions with their checks inline (moved here from the core's cards).
    /** Another mod's action did not run: the rule's owner lacks the logic level on the controller's network. */
    public static final String WHY_ADDON_DENIED = LogicLang.add("why.addon_denied",
            "The rule's owner has no logic access to this network, so this other mod's action did not run");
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
                    ask(context, null, Math.clamp(context.number(PRIORITY), -MAX_PRIORITY, MAX_PRIORITY), 0,
                            (c, item) -> new SetPriority(c.label(LABEL_NAME)));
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
                    ask(context, item(context), Math.clamp(context.number(AMOUNT), 1, MAX), 0,
                            (c, item) -> new MoveItems(item, c.label(FROM), c.label(TO)));
                }
            },
            NodeHints.NONE.reachingNetworks().takingRuntimeItem().fittingBranches().withLabels(FROM, TO)
                    .withInputCheck(StorageActions::moveSides).withNetworkCheck(StorageActions::moveNetworks)
                    .withEachSentence(settings -> Optional.of(key("node.move_items.each_sentence")))
                    .withMissingSentence(settings -> Optional.of(key("node.move_items.missing_sentence"))));
    /**
     * A notice's text and channels are its settings, so its action is made when the rule compiles; a text wired into
     * "text" replaces the message when it fires.
     */
    public static final NodeType NOTIFY = register("notify", "Notify", 2, 1, 0, true, List.of(IN_DO, IN_TEXT),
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
                    if (!context.fired(DO) || !(context.prepared() instanceof Notify notice)) {
                        return;
                    }
                    // A wired text replaces the message; the notice is made when it fires, not per run.
                    context.act(context.isWired(TEXT) ? notice.with(context.text(TEXT).strip()) : notice);
                }
            }, NodeHints.NONE.fittingBranches());
    /**
     * Raises an alert when "when" fires: a sound and a toast for the network owner's team within a range of the
     * controller, and a team chat line. At most once per its cooldown, never shorter than
     * {@code logic.alertMinCooldownSeconds}; when it last alerted is kept with the rule. A text wired into "text"
     * replaces the message.
     */
    public static final NodeType ALERT = register("alert", "Alert", 2, 2, 1, false, List.of(IN_DO, IN_TEXT),
            List.of(SettingSpec.text(TEXT, true, "Message"), SettingSpec.flag(SOUND, true, "Sound"),
                    SettingSpec.flag(TOAST, true, "Team toast"), SettingSpec.flag(CHAT, true, "Team chat"),
                    SettingSpec.number(RADIUS, 1, MAX_ALERT_RADIUS, 32, "Radius (blocks)"),
                    SettingSpec.number(COOLDOWN, 1, NodeTypes.MAX_SECONDS, 30, "Cooldown (seconds)")),
            new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    return new Alert(settings.text(TEXT).strip(), settings.number(SOUND) != 0,
                            settings.number(TOAST) != 0, settings.number(CHAT) != 0, (int) settings.number(RADIUS),
                            settings.number(COOLDOWN));
                }

                @Override
                public void evaluate(NodeContext context) {
                    if (context.fired(DO) && context.prepared() instanceof Alert alert) {
                        alert(context, alert);
                    }
                }
            }, NodeHints.NONE);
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
                        ask(context, item, 0, 0, (c, it) -> new CancelCraft(it, Boolean.TRUE.equals(c.prepared())));
                    }
                }
            },
            NodeHints.NONE.takingRuntimeItem().fittingBranches()
                    .withEachSentence(settings -> Optional.of(key("node.cancel_craft.each_sentence")))
                    .withMissingSentence(settings -> Optional.of(key("node.cancel_craft.missing_sentence"))));
    /**
     * Shows a text on the labelled display panels and display parts, as their text source; {@code {a}} and {@code {b}}
     * in it show the inputs, and a text wired into "text" replaces the message. Writes when "when" fires, or, unwired,
     * whenever a or b changes. The controller writes one display at most once per {@code logic.displayWriteTicks}; a
     * later text waits for that and is then shown.
     */
    public static final NodeType WRITE_DISPLAY = register("write_display", "Write to display", 2, 2, 0, false,
            List.of(Port.optional(DO, EVENT, "When"), Port.optional("a", NUMBER, "A"), Port.optional("b", NUMBER, "B"),
                    IN_LABEL, IN_TEXT),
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
                        StorageAction action = ask(context, null, context.number("a"), context.number("b"),
                                (c, item) -> new WriteDisplay(c.label(LABEL_NAME), (String) c.prepared()));
                        if (action instanceof WriteDisplay display) {
                            // A wired text replaces the message; the last one asked in a run is shown.
                            display.shown = context.isWired(TEXT) ? context.text(TEXT).strip() : null;
                        }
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
                    if (context.fired(DO)) {
                        ask(context, item(context), 0, 0, (c, item) -> {
                            FilterChange change = (FilterChange) c.prepared();
                            return new SetFilter(c.label(LABEL_NAME), item, change.slot, change.portMode);
                        });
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
                    ask(context, item(context), state == Checks.YES ? 1 : 0, 0,
                            (c, item) -> new StockSwitch(c.label(LABEL_NAME), item));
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
                    if (!context.isWired(DO) || context.fired(DO)) {
                        ask(context, item(context), Math.max(0, context.number(AMOUNT)), 0,
                                (c, item) -> new StockSet(c.label(LABEL_NAME), item, (Integer) c.prepared()));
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
                    if (context.fired(DO)) {
                        ask(context, item(context), Math.clamp(context.number(AMOUNT), 1, MAX), 0, (c, item) -> {
                            PoolSettings pool = (PoolSettings) c.prepared();
                            return new PoolSend(item, c.label(LABEL_NAME), pool.strategy, pool.idleValue, pool.idle);
                        });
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
                    ask(context, null, Math.clamp(context.number(PRIORITY), 1, 5), 0,
                            (c, item) -> new SetPowerPriority(c.label(LABEL_NAME)));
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
        describe(ALERT,
                "Plays a sound and shows a toast to the team near the controller, and posts to team chat; at most once per cooldown.",
                "alert \"{text}\"");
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
    static @Nullable Object item(NodeContext context) {
        return ((HostedNode) context).item(ITEM_NAME);
    }

    // Behaviours. They run on the server thread during a rule's run and allocate nothing once warm.

    private static void switchDevice(NodeContext context) {
        long state = context.yes(ON) ? Checks.YES : Checks.NO;
        if (state != context.memory(0)) {
            context.setMemory(0, state);
            ask(context, null, state == Checks.YES ? 1 : 0, 0, (c, item) -> new SwitchDevice(c.label(LABEL_NAME)));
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
        CraftLookup<Object> jobs = crafts(context);
        if (jobs != null && jobs.craftRunning(item, network)) {
            context.explain(LogicLang.WHY_CRAFT_RUNNING, 0, 0);
            return;
        }
        ask(context, item, Math.clamp(context.number(AMOUNT), 1, MAX), 0,
                (c, it) -> new RequestCraft(it, c.label(NETWORK)));
    }

    /** The host's read-only craft lookup, or null when it offers none. */
    @SuppressWarnings("unchecked") // the host's lookup takes the items its graphs hold
    private static @Nullable CraftLookup<Object> crafts(NodeContext context) {
        return context.service(CraftLookup.class).orElse(null);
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
    // the same target, so the last value asked wins; one-shot work is kept once per target, whatever amount comes
    // again. A node reuses its action objects from run to run (one per item, kept in its evaluator), so asking for an
    // action allocates nothing once warm: an action's target is fixed when it is made, its value set when asked.

    /** Makes a node's action for an item; non-capturing, so passing one allocates nothing. */
    @FunctionalInterface
    interface Maker {
        StorageAction make(NodeContext context, @Nullable Object item);
    }

    /**
     * Asks for {@code alert} unless the node alerted less than its cooldown ago (memory slot 0: the game time it last
     * alerted plus one, 0 before, written when the alert is performed). The cooldown is the node's, at least the
     * server's minimum. A last alert in the future (the clock was set back) is long enough ago.
     */
    private static void alert(NodeContext context, Alert alert) {
        Optional<AlertLimits> limits = context.service(AlertLimits.class);
        long seconds = limits.isPresent()
                ? Math.max(alert.cooldown, limits.get().minCooldownSeconds())
                : alert.cooldown;
        long ticks = seconds * NodeTypes.TICKS_PER_SECOND;
        long last = context.memory(0);
        long now = context.gameTime();
        if (last != 0 && now >= last - 1 && now - (last - 1) < ticks) {
            long left = (ticks - (now - (last - 1)) + NodeTypes.TICKS_PER_SECOND - 1) / NodeTypes.TICKS_PER_SECOND;
            context.explain(WHY_ALERT_COOLDOWN, left, seconds);
            return;
        }
        Alert asked = context.isWired(TEXT) ? alert.with(context.text(TEXT).strip()) : alert;
        asked.performedAt = now + 1;
        context.act(asked);
    }

    /**
     * Asks for the node's action on {@code item} with {@code value} (and {@code second}): its reused action object,
     * made the first time. A setting asked again in the same run takes the later value; one-shot work keeps the first.
     */
    static StorageAction ask(NodeContext context, @Nullable Object item, long value, long second, Maker maker) {
        HostedNode hosted = (HostedNode) context;
        Reused reused;
        if (hosted.kept() instanceof Reused kept) {
            reused = kept;
        } else {
            reused = new Reused();
            hosted.keep(reused);
        }
        StorageAction action = reused.get(item);
        if (action == null) {
            action = maker.make(context, item);
            reused.put(item, action);
        }
        long run = hosted.run();
        if (action.run != run || action.replaces()) {
            action.value = value;
            action.second = second;
        }
        action.run = run;
        context.act(action);
        return action;
    }

    /** A node's reused actions by item: the last one at hand, the rest in a map that never outgrows {@link #MOST}. */
    private static final class Reused {
        private static final int MOST = 512;
        private static final Object NO_ITEM = new Object();
        private @Nullable Object lastItem;
        private @Nullable StorageAction last;
        private final HashMap<Object, StorageAction> byItem = new HashMap<>();

        @Nullable
        StorageAction get(@Nullable Object item) {
            Object key = item == null ? NO_ITEM : item;
            if (last != null && key.equals(lastItem)) {
                return last;
            }
            StorageAction found = byItem.get(key);
            if (found != null) {
                lastItem = key;
                last = found;
            }
            return found;
        }

        void put(@Nullable Object item, StorageAction action) {
            Object key = item == null ? NO_ITEM : item;
            if (byItem.size() >= MOST) {
                byItem.clear();
            }
            byItem.put(key, action);
            lastItem = key;
            last = action;
        }
    }

    /**
     * Storage's own actions, which the Logic Controller carries out and records itself, simulating or not. Equal by
     * their target (the value is not part of it); a node changes {@link #value} only between runs, or within a run for
     * a setting asked again.
     */
    public abstract static sealed class StorageAction implements NodeAction
            permits SwitchDevice, SetPriority, SetPowerPriority, RequestCraft, MoveItems, Notify, Alert, CancelCraft,
            WriteDisplay, SetFilter, SetTask, StockSwitch, StockSet, PoolSend, HologramActions.HologramChange {
        /** The item it is about; null for none. */
        final @Nullable Object item;
        /** The run it was last asked in; -1 before. */
        long run = -1;
        /** The value asked: on (1) or off (0), a priority, an amount, a display's A. */
        long value;
        /** A display's B; 0 for the others. */
        long second;

        StorageAction(@Nullable Object item) {
            this.item = item;
        }

        /** The controller's action service, or null when the host offers none. */
        @SuppressWarnings("unchecked") // the host's actions take the items its graphs hold
        static @Nullable ActionHost<Object> host(LogicServices services) {
            return services.service(ActionHost.class).orElse(null);
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return equals(other);
        }

        @Override
        public String toString() {
            return getClass().getSimpleName() + "[" + item + " " + value + "]";
        }
    }

    /** Switch labelled devices on or off: a setting. */
    static final class SwitchDevice extends StorageAction {
        private final String label;

        SwitchDevice(String label) {
            super(null);
            this.label = label;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.switchDevice(label, value != 0);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof SwitchDevice that && label.equals(that.label);
        }

        @Override
        public int hashCode() {
            return label.hashCode();
        }
    }

    /** Set labelled devices' storage priority: a setting. */
    static final class SetPriority extends StorageAction {
        private final String label;

        SetPriority(String label) {
            super(null);
            this.label = label;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.setPriority(label, value);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof SetPriority that && label.equals(that.label);
        }

        @Override
        public int hashCode() {
            return label.hashCode();
        }
    }

    /** Set labelled devices' power priority: a setting. */
    static final class SetPowerPriority extends StorageAction {
        private final String label;

        SetPowerPriority(String label) {
            super(null);
            this.label = label;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.setPowerPriority(label, value);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof SetPowerPriority that && label.equals(that.label);
        }

        @Override
        public int hashCode() {
            return label.hashCode();
        }
    }

    /** One craft request per item and network in a run: a second one with another amount is the same work. */
    static final class RequestCraft extends StorageAction {
        private final String network;

        RequestCraft(@Nullable Object item, String network) {
            super(item);
            this.network = network;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            Object asked = item;
            if (host != null && asked != null) {
                host.requestCraft(asked, value, network);
            }
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof RequestCraft that && Objects.equals(item, that.item)
                    && network.equals(that.network);
        }

        @Override
        public int hashCode() {
            return Objects.hash(item, network);
        }
    }

    /** One move per item and sides in a run. A move without an item (none wired in this run) moves nothing. */
    static final class MoveItems extends StorageAction {
        private final String from;
        private final String to;

        MoveItems(@Nullable Object item, String from, String to) {
            super(item);
            this.from = from;
            this.to = to;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            Object moved = item;
            if (host != null && moved != null) {
                host.moveItems(moved, from, to, value);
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
     * A notice, made when the rule compiles; {@link StorageActions#ITEM_PLACEHOLDER} in its text names the run's
     * missing item (a crafting-job-failed node fired).
     */
    static final class Notify extends StorageAction {
        private final String text;
        private final int channels;

        Notify(String text, int channels) {
            super(null);
            this.text = text;
            this.channels = channels;
        }

        /** This notice with {@code shown} for its text: itself when the text is the same. */
        Notify with(String shown) {
            return shown.equals(text) ? this : new Notify(shown, channels);
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host == null) {
                return;
            }
            String shown = text;
            if (text.contains(ITEM_PLACEHOLDER)) {
                ActingNode node = services.service(ActingNode.class).orElse(null);
                Object runItem = node == null ? null : node.runItem();
                if (runItem != null) {
                    shown = text.replace(ITEM_PLACEHOLDER, host.itemName(runItem));
                }
            }
            host.notify(shown, channels);
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Notify that && text.equals(that.text) && channels == that.channels;
        }

        @Override
        public int hashCode() {
            return text.hashCode() * 31 + channels;
        }
    }

    /** An alert, made when the rule compiles; a wired text makes one with that text when it fires. */
    static final class Alert extends StorageAction {
        private final String text;
        private final boolean sound;
        private final boolean toast;
        private final boolean chat;
        private final int radius;
        /** The node's cooldown in seconds; not part of the action's target. */
        final long cooldown;
        /** The game time plus one it was asked at: what the cooldown keeps once the host performs it. */
        long performedAt;

        Alert(String text, boolean sound, boolean toast, boolean chat, int radius, long cooldown) {
            super(null);
            this.text = text;
            this.sound = sound;
            this.toast = toast;
            this.chat = chat;
            this.radius = radius;
            this.cooldown = cooldown;
        }

        /** This alert with {@code shown} for its text: itself when the text is the same. */
        Alert with(String shown) {
            return shown.equals(text) ? this : new Alert(shown, sound, toast, chat, radius, cooldown);
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.alert(text, sound, toast, chat, radius);
                // The cooldown starts only now: an equal alert dropped before the run's end never gets here.
                ActingNode node = services.service(ActingNode.class).orElse(null);
                if (node != null) {
                    node.setMemory(0, performedAt);
                }
            }
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Alert that && text.equals(that.text) && sound == that.sound && toast == that.toast
                    && chat == that.chat && radius == that.radius;
        }

        @Override
        public int hashCode() {
            return Objects.hash(text, sound, toast, chat, radius);
        }
    }

    static final class CancelCraft extends StorageAction {
        private final boolean ownOnly;

        CancelCraft(@Nullable Object item, boolean ownOnly) {
            super(item);
            this.ownOnly = ownOnly;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            Object cancelled = item;
            if (host != null && cancelled != null) {
                host.cancelCraft(cancelled, ownOnly);
            }
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof CancelCraft that && Objects.equals(item, that.item) && ownOnly == that.ownOnly;
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(item) * 31 + (ownOnly ? 1 : 0);
        }
    }

    /** A display's text with A and B: a setting, the last one of a run for the label wins. */
    static final class WriteDisplay extends StorageAction {
        private final String label;
        private final String text;
        /** A wired text shown in place of {@link #text}; null for the setting's. */
        @Nullable
        String shown;

        WriteDisplay(String label, String text) {
            super(null);
            this.label = label;
            this.text = text;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                String message = shown;
                host.writeDisplay(label, message != null ? message : text, value, second);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof WriteDisplay that && label.equals(that.label);
        }

        @Override
        public int hashCode() {
            return label.hashCode();
        }
    }

    static final class SetFilter extends StorageAction {
        private final String label;
        private final int slot;
        private final int portMode;

        SetFilter(String label, @Nullable Object item, int slot, int portMode) {
            super(item);
            this.label = label;
            this.slot = slot;
            this.portMode = portMode;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.setFilter(label, item, slot, portMode);
            }
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof SetFilter that && label.equals(that.label) && Objects.equals(item, that.item)
                    && slot == that.slot && portMode == that.portMode;
        }

        @Override
        public int hashCode() {
            return Objects.hash(label, item, slot, portMode);
        }
    }

    /** Tick or open a board's task: a setting, made when the rule compiles (one for done, one for open). */
    static final class SetTask extends StorageAction {
        private final String name;
        private final boolean done;

        SetTask(String name, boolean done) {
            super(null);
            this.name = name;
            this.done = done;
        }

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

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof SetTask that && name.equals(that.name) && done == that.done;
        }

        @Override
        public int hashCode() {
            return name.hashCode() * 31 + (done ? 1 : 0);
        }
    }

    /** Switch a stock keeper's rule for the item (every rule when none) on or off: a setting. */
    static final class StockSwitch extends StorageAction {
        private final String label;

        StockSwitch(String label, @Nullable Object item) {
            super(item);
            this.label = label;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.switchStockRule(label, item, value != 0);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof StockSwitch that && label.equals(that.label) && Objects.equals(item, that.item);
        }

        @Override
        public int hashCode() {
            return label.hashCode() * 31 + Objects.hashCode(item);
        }
    }

    /** A stock rule's amount: a setting per label, item and field. Needs an item. */
    static final class StockSet extends StorageAction {
        private final String label;
        private final int field;

        StockSet(String label, @Nullable Object item, int field) {
            super(item);
            this.label = label;
            this.field = field;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            Object rule = item;
            if (host != null && rule != null) {
                host.setStockAmount(label, rule, field, value);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof StockSet that && label.equals(that.label) && Objects.equals(item, that.item)
                    && field == that.field;
        }

        @Override
        public int hashCode() {
            return (label.hashCode() * 31 + Objects.hashCode(item)) * 31 + field;
        }
    }

    /**
     * A pool send; the node's memory is whose turn round robin and spread evenly serve next, which the controller says
     * after the send. One per item and pool in a run; without an item it sends nothing.
     */
    static final class PoolSend extends StorageAction {
        private final String label;
        private final int strategy;
        private final String idleValue;
        private final long idle;

        PoolSend(@Nullable Object item, String label, int strategy, String idleValue, long idle) {
            super(item);
            this.label = label;
            this.strategy = strategy;
            this.idleValue = idleValue;
            this.idle = idle;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            ActingNode node = services.service(ActingNode.class).orElse(null);
            Object sent = item;
            if (host == null || node == null || sent == null) {
                return;
            }
            node.setMemory(0, host.sendToPool(sent, label, value, strategy, idleValue, idle, node.memory(0)));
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
