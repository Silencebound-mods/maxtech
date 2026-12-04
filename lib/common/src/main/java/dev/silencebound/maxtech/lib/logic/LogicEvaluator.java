package dev.silencebound.maxtech.lib.logic;

import dev.silencebound.maxtech.lib.api.logic.ActionBatch;
import dev.silencebound.maxtech.lib.api.logic.LogicList;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicServices;
import dev.silencebound.maxtech.lib.api.logic.NodeAction;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.api.logic.NodeKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Runs one compiled graph. Holds the graph's changing state: wire values, memory, what changed since the last run, and
 * the actions of the run in progress. Server thread only.
 *
 * <p>
 * Events only (PRD 8.1): the controller calls {@link #changed} when a watched value changed and {@link #signal} when a
 * watched event happened; several calls before a run count once. {@link #pending} says whether a run has work, and
 * {@link #run} runs only the nodes downstream of what changed, in the compiled order. Triggers fire on threshold
 * crossings with a switch-back value, not on every change. Actions are collected while nodes run, duplicates within the
 * run are dropped (one-shot work) or replaced (settings), and the batch goes to the {@link LogicContext} once at the
 * end, only when the run ended without error: the core's own actions through its methods, behaviour nodes' actions
 * ({@link NodeAction}, kept in an {@link ActionBatch}) through {@link LogicContext#perform}, all in the order the run
 * asked for them. A delay asks for a wake ({@link #nextWake}); nothing polls.
 *
 * <p>
 * Each run counts its cost in checks ({@link #lastCost}): the node type's cost per node evaluated plus
 * {@link #READ_COST} per value read from the context. Its actions cost action points apart from that
 * ({@link #lastActionPoints}). The controller charges both against the team's budgets; a graph evaluates at most once
 * per tick, and a loop through a Remember or Delay node asks for another run next tick ({@link #wantsRerun}).
 * {@link #run} allocates nothing.
 *
 * @param <K>
 *            what items are
 */
public final class LogicEvaluator<K> {
    /** Checks one read from the context costs (a watched value, or whether a craft is running). */
    public static final int READ_COST = 2;
    /** {@link #nextWake} when no delay is waiting. */
    public static final long NO_WAKE = Long.MAX_VALUE;

    // A statistics node's memory: where the next sample goes, how many it holds, when its oldest sample in a seconds
    // window leaves it (0: none), then the ring of values and the ring of their game times.
    private static final int STATS_HEAD = 0;
    private static final int STATS_COUNT = 1;
    private static final int STATS_DUE = 2;
    private static final int STATS_VALUES = 3;
    private static final int STATS_TIMES = STATS_VALUES + NodeTypes.STATS_RING;
    /** Longs of memory a statistics node keeps. */
    static final int STATS_MEMORY = STATS_TIMES + NodeTypes.STATS_RING;
    // A change-per-second node's memory: the last sample, its game time + 1 (0: none yet), the rate.
    private static final int RATE_LAST = 0;
    private static final int RATE_TIME = 1;
    private static final int RATE_VALUE = 2;
    /** Statistics and rates work within this, so sums of a ring and differences times 20 never overflow. */
    private static final long SAFE = SettingSpec.MAX_NUMBER / 2;
    private static final long[] NO_LIMITS = new long[0];

    private final CompiledGraph<K> graph;
    private final CompiledNode<K>[] nodes;
    private final long[] values;
    /**
     * Per slot, the list ({@link LiveList}) or text ({@link LiveText}) a list or text slot holds; null for the rest.
     * Made with the evaluator; a slot's value counts its changes.
     */
    private final @Nullable Object[] objects;
    /** The empty list a list input without a list slot reads. */
    private static final LiveList NO_LIST = new LiveList();
    private final long[] memory;
    private final boolean[] dirty;
    private final boolean[] nextDirty;
    private final boolean[] watchDirty;
    private final boolean[] watchSignal;
    /** Per signal watch, the amounts told with it since the last run (items moved, items missing). */
    private final long[] signalAmount;
    /**
     * Per signal watch, the first item told with it since the last run (a failed job's missing item) and the line the
     * why trace shows for it; null and empty when none.
     */
    private final @Nullable Object[] signalItem;
    private final String[] signalText;
    /** Per signal watch, {@link #signalItem} and {@link #signalText} as this run read them. */
    private final @Nullable Object[] watchItem;
    private final String[] watchText;
    /**
     * Per node position, the item a crafting-job-failed node gave in run {@link #nodeItemRun}: what nodes whose item
     * input its "missing item" output feeds take ({@link CompiledNode#itemFrom}). Only valid in that run.
     */
    private final @Nullable Object[] nodeItem;
    private final long[] nodeItemRun;
    /** The missing item of a crafting-job-failed node that fired in run {@link #runItemRun}; a notice's {item}. */
    private @Nullable K runItem;
    private long runItemRun;
    private final long[] watchValue;
    /** Per watch, whether only behaviour nodes read it; see {@link #matters}. */
    private final boolean[] behavioursOnly;
    /**
     * Per watch read only by crossings the evaluator checks itself ({@link CompiledNode.Behaving#crossing}) whose value
     * output nothing reads: per crossing its memory slot, mode, limit and switch-back value, so {@link #matters} reads
     * one array; empty for other watches (a watch has at least one reader).
     */
    private final long[][] crossingLimits;
    /** Per watch, per node reading it ({@link CompiledGraph#watchNodes}), the node's own index of the watch. */
    private final int[][] watchLocal;
    private final long[] actionRun;
    private final long[] actionValue;
    /** Per action slot, the position of the node whose action the run sends (the last one, for settings). */
    private final int[] actionEmitter;
    private final int[] touched;
    private final RunTrace trace = new RunTrace();
    /** Per value slot, how often its event fired; read only for slots that feed a loop-closing wire. */
    private final long[] fireCount;
    /** Per node position, where its inputs start in {@link #lateSeen}. */
    private final int[] inputBase;
    /** Per input of every node, how many of its loop-closing wire's events the node has taken. */
    private final long[] lateSeen;
    /** The position of the node being evaluated. */
    private int current;
    private int touchedCount;
    /** The id of the current (or last) run; event outputs hold the id of the run they fired in. 0 before any run. */
    private long run;
    private int cost;
    /** Action points the actions of the current (or last) run cost; see {@link NodeType#actionPoints}. */
    private int points;
    private boolean rerun;
    private boolean wanted;
    private long nextWake = NO_WAKE;
    /** The id of the action node being sent to the context, for {@link #why}; -1 outside a flush. */
    private int acting = -1;
    /** The id of the node reading through {@link LogicContext#readEach} now; -1 otherwise. */
    private int reading = -1;
    /** A why line {@link #whyRead} kept for after the branch passes: its node (-1 for none), reason and text. */
    private int readWhyNode = -1;
    private String readWhyKey = "";
    private String readWhyText = "";
    /** Per watch, whether every run reads it again ({@link WatchKind#volatileValue()}). */
    private final boolean[] volatileWatch;
    /** The graph starts with its next run: graph-start nodes fire then. Set when made and by {@link #restart}. */
    private boolean starting = true;
    /** What script nodes see; one per evaluator, bound to the node running. */
    private final Script scriptContext = new Script();
    /** What behaviour nodes see; one per evaluator, bound to the node running. */
    private final NodeRun nodeRun = new NodeRun();
    /** What an action of a behaviour node is performed with: the context's services and the acting node. */
    private final Acting actingServices = new Acting();
    /**
     * The behaviour nodes' actions of the run outside For each passes, and per kept action the position of the node
     * that asked (the later one, for a setting asked again).
     */
    private final ActionBatch batch = new ActionBatch();
    private int[] batchNode = new int[8];
    /** The behaviour nodes' actions of For each and call passes, one per item, with their nodes. */
    private final ActionBatch eachBatch = new ActionBatch();
    private int[] eachBatchNode = new int[8];
    /**
     * The run's actions outside passes in the order first asked: a core action slot's index in {@link #touched}, or
     * {@code -1 - i} for {@link #batch}'s action i. {@link #eachOrder} is the same for passes, over the per-item queue.
     */
    private int[] order = new int[8];
    private int orderCount;
    private int[] eachOrder = new int[8];
    private int eachOrderCount;
    /** Behaviour nodes' actions the last run sent to the context. */
    private int behaviourActions;
    /** Per node position, what the host's behaviour keeps there ({@link HostedNode#kept}). */
    private final @Nullable Object[] hostKept;
    /** The id of the script node that failed in the last run, or -1. */
    private int scriptFailedNode = -1;
    /** The failed script's message; empty when none failed. */
    private String scriptFailure = "";
    /**
     * Per node position, the run that last evaluated it, for the editor's step and replay view; null (and never
     * written) unless {@link #trackEvaluated} turned it on, so a rule nobody debugs pays nothing for it.
     */
    private long @Nullable [] evaluatedIn;

    // For each (M7L2 row 18).
    /** The item of the pass a For each is running, which its branch's nodes with an item from it take; else null. */
    private @Nullable K currentItem;
    /** Whether a For each's or a call's pass is running: actions go to the per-item queue. */
    private boolean iterating;
    /** Most calls one rule holds waiting (M7L2 row 19). */
    public static final int MAX_CALLS = 256;
    /** Calls from other rules waiting for the next run: per call, the item parameter and item, number and number. */
    private int[] callItemParam = new int[0];
    private @Nullable Object[] callItem = new Object[0];
    private int[] callNumberParam = new int[0];
    private long[] callNumber = new long[0];
    private int callCount;
    /** During a call's pass, each parameter's item; null outside passes. */
    private @Nullable Object[] passItems = new Object[0];
    /** Items the run may still go through over all its For each nodes; -1 until the first For each asks. */
    private int eachLeft;
    /** The items of the For each running now, reused from run to run. */
    private final List<K> eachItems = new ArrayList<>();
    /** What the context hands for one source entry, before repeats are dropped. */
    private final List<K> eachScratch = new ArrayList<>();
    /** The per-item actions of the run: the emitting node's position, the item and the value. Grows, never shrinks. */
    private int[] eachNode = new int[0];
    private Object[] eachItem = new Object[0];
    /** In {@link #eachItem}: an action without an item (a notice). */
    private static final Object NO_ITEM = new Object();
    private long[] eachValue = new long[0];
    private int eachCount;
    /** The per-item queue's lookup table by action and item: queue index, and the run that wrote it (else free). */
    private int[] queueSlot = new int[0];
    private long[] queueMark = new long[0];
    /** Items a For each has gathered so far, as a table marked by {@link #seenRound}; made at the first For each. */
    private Object[] seenKey = new Object[0];
    private long[] seenMark = new long[0];
    private long seenRound;
    /**
     * Slots of {@link #seenKey}: a power of two, eight times the most items one For each gathers
     * ({@link ForEach#HARD_MAX_ITEMS} + 1).
     */
    private static final int SEEN_SIZE = 8192;

    public LogicEvaluator(CompiledGraph<K> graph) {
        this.graph = graph;
        this.nodes = graph.nodes;
        int n = nodes.length;
        values = graph.initialValues.clone();
        objects = new Object[values.length];
        for (int slot = 0; slot < values.length; slot++) {
            Object template = graph.slotTemplates[slot];
            if (template instanceof CompiledGraph.ListSlot) {
                objects[slot] = new LiveList();
            } else if (template instanceof String text) {
                objects[slot] = new LiveText(text);
            }
        }
        memory = new long[graph.memory];
        dirty = new boolean[n];
        nextDirty = new boolean[n];
        int watches = graph.watches().size();
        watchDirty = new boolean[watches];
        watchSignal = new boolean[watches];
        signalAmount = new long[watches];
        signalItem = new Object[watches];
        signalText = new String[watches];
        watchItem = new Object[watches];
        watchText = new String[watches];
        Arrays.fill(signalText, "");
        Arrays.fill(watchText, "");
        nodeItem = new Object[n];
        nodeItemRun = new long[n];
        hostKept = new Object[n];
        watchValue = new long[watches];
        behavioursOnly = new boolean[watches];
        crossingLimits = new long[watches][];
        watchLocal = new int[watches][];
        volatileWatch = new boolean[watches];
        for (int w = 0; w < watches; w++) {
            behavioursOnly[w] = behavioursOnly(graph, w);
            crossingLimits[w] = behavioursOnly[w] ? crossingLimits(graph, w) : NO_LIMITS;
            int[] readers = graph.watchNodes[w];
            watchLocal[w] = new int[readers.length];
            for (int r = 0; r < readers.length; r++) {
                CompiledNode.Behaving reader = graph.nodes[readers[r]].behaving;
                watchLocal[w][r] = reader == null ? -1 : reader.local(w);
            }
            volatileWatch[w] = graph.watches().get(w).kind().volatileValue();
        }
        int actions = graph.actionNodes.length;
        actionRun = new long[actions];
        actionValue = new long[actions];
        actionEmitter = new int[actions];
        touched = new int[actions];
        fireCount = new long[values.length];
        inputBase = new int[n];
        int inputs = 0;
        for (int pos = 0; pos < n; pos++) {
            inputBase[pos] = inputs;
            inputs += nodes[pos].in.length;
        }
        lateSeen = new long[inputs];
        everythingChanged();
    }

    public CompiledGraph<K> graph() {
        return graph;
    }

    /** Whether every node reading watch {@code watch} is a behaviour node, which {@link #matters} asks. */
    private static <K> boolean behavioursOnly(CompiledGraph<K> graph, int watch) {
        for (int pos : graph.watchNodes[watch]) {
            if (graph.nodes[pos].behaving == null) {
                return false;
            }
        }
        return true;
    }

    /**
     * The limits of the crossings reading watch {@code watch} ({@link #crossingLimits}), or none when some reader is no
     * such crossing or its value output is read.
     */
    private static <K> long[] crossingLimits(CompiledGraph<K> graph, int watch) {
        int[] readers = graph.watchNodes[watch];
        long[] limits = new long[readers.length * 4];
        for (int r = 0; r < readers.length; r++) {
            CompiledNode<K> node = graph.nodes[readers[r]];
            CompiledNode.Behaving behaving = node.behaving;
            if (behaving == null || !behaving.crossing || behaving.crossValueUsed) {
                return NO_LIMITS;
            }
            limits[r * 4] = node.mem;
            limits[r * 4 + 1] = behaving.crossMode;
            limits[r * 4 + 2] = behaving.crossThreshold;
            limits[r * 4 + 3] = behaving.crossSwitchBack;
        }
        return limits;
    }

    /**
     * Whether {@code value} as the new value of watch {@code watch} can change anything in the next run: false only
     * when every node reading the watch is a behaviour node whose {@link NodeBehaviour#matters} says no (a crossing
     * whose remembered state the value keeps, and nothing reads its value). The host asks before {@link #changed}, so a
     * change that crosses no limit costs no run (PRD 8.1: triggers fire on crossings). Marks nothing; allocates
     * nothing.
     */
    public boolean matters(int watch, long value) {
        if (!behavioursOnly[watch]) {
            return true;
        }
        long[] limits = crossingLimits[watch];
        if (limits.length > 0) {
            return crossingMatters(limits, value);
        }
        NodeRun context = nodeRun;
        int[] readers = graph.watchNodes[watch];
        int[] locals = watchLocal[watch];
        for (int r = 0; r < readers.length; r++) {
            int pos = readers[r];
            CompiledNode<K> node = nodes[pos];
            CompiledNode.Behaving behaving = node.behaving;
            if (behaving == null) {
                return true;
            }
            if (behaving.crossing) {
                if (crosses(node, behaving, value)) {
                    context.unbind();
                    return true;
                }
                continue;
            }
            context.bind(node, pos);
            try {
                if (behaving.behaviour.matters(context, locals[r], value)) {
                    context.unbind();
                    return true;
                }
            } catch (RuntimeException e) {
                // A failing behaviour wakes the rule, whose run then reports it.
                context.unbind();
                return true;
            }
        }
        context.unbind();
        return false;
    }

    /** {@link #matters} for a watch only crossings read: the busiest check there is (an item count). */
    private boolean crossingMatters(long[] limits, long value) {
        for (int i = 0; i < limits.length; i += 4) {
            long was = memory[(int) limits[i]];
            if (Checks.state((int) limits[i + 1], value, limits[i + 2], limits[i + 3], 0, was) != was) {
                return true;
            }
        }
        return false;
    }

    /** {@link CrossingBehaviour#matters} without the calls through the node's context. */
    private boolean crosses(CompiledNode<K> node, CompiledNode.Behaving behaving, long value) {
        if (behaving.crossValueUsed) {
            return true;
        }
        long was = memory[node.mem];
        return Checks.state(behaving.crossMode, value, behaving.crossThreshold, behaving.crossSwitchBack, 0,
                was) != was;
    }

    /** Watch {@code watch}'s value changed; the next run reads it again and runs the nodes it feeds. */
    public void changed(int watch) {
        watchDirty[watch] = true;
        wanted = true;
    }

    /** The event watch {@code watch} happened (a crafting job finished); the next run fires its nodes once. */
    public void signal(int watch) {
        watchSignal[watch] = true;
        wanted = true;
    }

    /**
     * The event watch {@code watch} happened with {@code amount} (items moved, items missing): the next run fires its
     * nodes once, with the amounts of every signal since the last run added up (never past the number range).
     */
    public void signal(int watch, long amount) {
        long sum = signalAmount[watch] + Math.clamp(amount, 0, SettingSpec.MAX_NUMBER);
        signalAmount[watch] = Math.min(sum, SettingSpec.MAX_NUMBER);
        signal(watch);
    }

    /**
     * {@link #signal(int, long)} with the item it is about and the why line's text for it: a failed crafting job's
     * first missing item, and every missing item. When several come before a run, the first one's item and text stay.
     */
    public void signal(int watch, long amount, @Nullable K item, String text) {
        if (item != null && signalItem[watch] == null) {
            signalItem[watch] = item;
            signalText[watch] = text;
        }
        signal(watch, amount);
    }

    /**
     * Rereads every watch and reruns every node on the next run, as after loading or when the network was unloaded;
     * memory keeps crossings from firing again.
     */
    public void everythingChanged() {
        Arrays.fill(dirty, true);
        for (int w = 0; w < watchDirty.length; w++) {
            watchDirty[w] = !graph.watches().get(w).kind().signal();
        }
        wanted = true;
    }

    /**
     * The graph starts again (switched on): its graph-start nodes fire on the next run, and every node reruns. A new
     * evaluator (a save, a load) starts that way by itself.
     */
    public void restart() {
        starting = true;
        everythingChanged();
    }

    /** Whether a run at {@code gameTime} has work: something changed, a loop asked to continue, or a delay is due. */
    public boolean pending(long gameTime) {
        return wanted || nextWake <= gameTime;
    }

    /** Runs the graph at {@code gameTime}, reading from and acting through {@code context}. */
    public void run(LogicContext<K> context, long gameTime) {
        nodeRun.host = context;
        actingServices.host = context;
        run++;
        cost = 0;
        points = 0;
        scriptFailedNode = -1;
        scriptFailure = "";
        trace.clear();
        readWhyNode = -1;
        touchedCount = 0;
        eachCount = 0;
        clearBehaviourActions();
        behaviourActions = 0;
        eachLeft = -1;
        rerun = false;
        wanted = false;
        List<Watch<K>> watches = graph.watches();
        for (int w = 0; w < watchDirty.length; w++) {
            if (watchDirty[w] || volatileWatch[w]) {
                watchDirty[w] = false;
                watchValue[w] = context.read(watches.get(w));
                cost += READ_COST;
                markAll(graph.watchNodes[w], dirty);
            } else if (watchSignal[w]) {
                watchValue[w] = signalAmount[w];
                signalAmount[w] = 0;
                watchItem[w] = signalItem[w];
                watchText[w] = signalText[w];
                signalItem[w] = null;
                signalText[w] = "";
                markAll(graph.watchNodes[w], dirty);
            }
        }
        for (int pos : graph.timed) {
            long due = dueAt(nodes[pos]);
            if (due != 0 && due <= gameTime) {
                dirty[pos] = true;
            }
        }
        for (int pos = 0; pos < nodes.length; pos++) {
            if (nextDirty[pos]) {
                nextDirty[pos] = false;
                dirty[pos] = true;
            }
        }
        for (int pos = 0; pos < nodes.length; pos++) {
            if (!dirty[pos]) {
                continue;
            }
            dirty[pos] = false;
            CompiledNode<K> node = nodes[pos];
            if (node.branch >= 0) {
                // A For each's branch runs only in its passes, from the For each itself.
                continue;
            }
            cost += node.type.cost();
            current = pos;
            if (evaluate(node, context, gameTime)) {
                markAll(node.down, dirty);
                if (node.lateDown.length > 0) {
                    markAll(node.lateDown, nextDirty);
                    rerun = true;
                }
            }
            if (scriptFailedNode >= 0) {
                // A script node failed: the run stops and nothing it asked for is carried out; the controller pauses
                // the graph.
                touchedCount = 0;
                eachCount = 0;
                clearBehaviourActions();
                break;
            }
        }
        // Signals were read by the nodes; clear them before the actions, which may signal again (kept for next run).
        Arrays.fill(watchSignal, false);
        flush(context);
        starting = false;
        nextWake = earliestDue();
        // A watch the actions changed (a device turned off) asks for the next run.
        wanted = rerun || anyWatchMarked();
    }

    private boolean anyWatchMarked() {
        for (int w = 0; w < watchDirty.length; w++) {
            if (watchDirty[w] || watchSignal[w]) {
                return true;
            }
        }
        return false;
    }

    private static void markAll(int[] positions, boolean[] marks) {
        for (int pos : positions) {
            marks[pos] = true;
        }
    }

    /** Runs one node; returns whether its outputs changed or an event fired, so the nodes it feeds must run. */
    private boolean evaluate(CompiledNode<K> node, LogicContext<K> context, long gameTime) {
        long[] seen = evaluatedIn;
        if (seen != null) {
            seen[current] = run;
        }
        int out = node.out;
        int m = node.mem;
        return switch (node.op) {
            case REDSTONE_CHANGES -> {
                long strength = Math.clamp(watchValue[node.watch], 0, 15);
                yield changeEvent(node, strength + 1, strength);
            }
            case RULE_CALLED -> {
                if (current == graph.callOwner) {
                    yield calls(node, context, gameTime);
                }
                if (watchSignal[node.watch]) {
                    fire(out);
                    yield true;
                }
                yield false;
            }
            case PLAYERS_NEAR -> {
                long players = Math.max(0, watchValue[node.watch]);
                boolean changed = set(out + 2, players > 0 ? 1 : 0);
                changed |= set(out + 3, players);
                long was = memory[m];
                memory[m] = players + 1;
                // 0 is "not looked yet": the first look fires nothing, as for labelled devices.
                if (was != 0 && players + 1 > was) {
                    fire(out);
                    changed = true;
                } else if (was != 0 && players + 1 < was) {
                    fire(out + 1);
                    changed = true;
                }
                yield changed;
            }
            case VARIABLE -> {
                long value = watchValue[node.watch];
                boolean changed = set(out, value);
                yield set(out + 1, value != 0 ? 1 : 0) || changed;
            }
            case SET_VARIABLE -> {
                // Unwired "when": the node runs when its value changed (or on a recheck), so it writes then.
                if (!wired(node, 0) || fired(node, 0)) {
                    emit(node, node.mode == 1 ? (values[node.in[2]] != 0 ? 1 : 0) : number(node, 1));
                }
                yield false;
            }
            case RUN_RULE -> {
                if (fired(node, 0)) {
                    // The amount argument; the item is the node's (or the pass's).
                    emit(node, number(node, 2));
                }
                yield false;
            }
            case WAIT_UNTIL -> waitUntil(node, gameTime);
            case SEQUENCE -> sequence(node, gameTime);
            case STEP_IS -> set(out, values[node.in[0]] == node.number ? 1 : 0);
            case SCRIPT -> script(node, gameTime);
            case BEHAVIOUR -> behave(node, gameTime);
            case FOR_EACH -> forEach(node, context, gameTime);
            case REDSTONE_STRENGTH -> {
                long strength = Math.clamp(watchValue[node.watch], 0, 15);
                boolean changed = set(out, strength);
                changed |= set(out + 1, strength > 0 ? 1 : 0);
                yield changed;
            }
            case CONSTANT, PARAMETER -> {
                yield set(out, node.number);
            }
            // The compiler inlines sub-rules: these never reach a compiled graph.
            case SUBRULE, SUBRULE_INPUT, SUBRULE_OUTPUT -> throw new IllegalStateException("Sub-rule node not inlined");
            case COMPARE -> {
                long value = values[node.in[0]];
                // A wired limit (M7L2 row 19) has no switch-back; a between check takes its bounds in either order.
                boolean wiredLimit = wired(node, 1);
                long threshold = wiredLimit ? number(node, 1) : node.threshold;
                long upper = node.upper;
                if (wiredLimit && node.mode == Checks.BETWEEN && upper < threshold) {
                    upper = threshold;
                    threshold = node.upper;
                }
                long switchBack = wiredLimit ? threshold : node.switchBack;
                if (node.branch >= 0) {
                    // In a For each's or a call's branch: checked afresh for each item, without switch-back or
                    // memory; "turned yes" fires for an item whose result is yes, "turned no" for one whose result is
                    // no.
                    long state = Checks.state(node.mode, value, threshold, switchBack, upper, Checks.NO);
                    set(out, state == Checks.YES ? 1 : 0);
                    fire(state == Checks.YES ? out + 1 : out + 2);
                    yield true;
                }
                long was = memory[m];
                long state = Checks.state(node.mode, value, threshold, switchBack, upper, was);
                // The result follows the state on every run, so after a load it shows the remembered state.
                boolean changed = set(out, state == Checks.YES ? 1 : 0);
                if (state == was) {
                    trace.add(node.id, LogicLang.WHY_STILL, value, limit(node, state));
                    yield changed;
                }
                memory[m] = state;
                if (state == Checks.YES) {
                    fire(out + 1);
                } else if (was == Checks.YES) {
                    fire(out + 2);
                }
                yield true;
            }
            case AND -> {
                yield set(out, values[node.in[0]] != 0 && values[node.in[1]] != 0 ? 1 : 0);
            }
            case OR -> {
                yield set(out, values[node.in[0]] != 0 || values[node.in[1]] != 0 ? 1 : 0);
            }
            case NOT -> {
                yield set(out, values[node.in[0]] != 0 ? 0 : 1);
            }
            case IF -> {
                if (!fired(node, 0)) {
                    yield false;
                }
                if (values[node.in[1]] != 0) {
                    fire(out);
                } else {
                    fire(out + 1);
                    trace.add(node.id, LogicLang.WHY_IF_NO, 0, 0);
                }
                yield true;
            }
            case LATCH -> {
                boolean set = fired(node, 0);
                if (fired(node, 1)) {
                    memory[m] = 0;
                } else if (set) {
                    memory[m] = 1;
                }
                yield set(out, memory[m]);
            }
            case COUNTER -> {
                long count = memory[m];
                boolean up = fired(node, 0);
                boolean down = fired(node, 1);
                if (fired(node, 2)) {
                    count = 0;
                } else {
                    if (up) {
                        count = Math.min(count + node.number, SettingSpec.MAX_NUMBER);
                    }
                    if (down) {
                        count = Math.max(count - node.number, -SettingSpec.MAX_NUMBER);
                    }
                }
                memory[m] = count;
                yield set(out, count);
            }
            case HOLD -> {
                if (fired(node, 1)) {
                    memory[m] = values[node.in[0]];
                }
                yield set(out, memory[m]);
            }
            case REDSTONE_OUT -> {
                long strength = values[node.in[0]] != 0 ? Math.clamp(values[node.in[1]], 0, 15) : 0;
                if (strength + 1 != memory[m]) {
                    memory[m] = strength + 1;
                    emit(node, strength);
                }
                yield false;
            }
            case DELAY -> {
                boolean done = false;
                long due = memory[m];
                if (due != 0 && due <= gameTime) {
                    memory[m] = 0;
                    fire(out);
                    done = true;
                }
                if (fired(node, 0)) {
                    if (memory[m] != 0) {
                        trace.add(node.id, LogicLang.WHY_DELAY_WAITING, memory[m] - gameTime, node.number);
                    } else {
                        memory[m] = gameTime + node.number;
                    }
                }
                yield done;
            }
            case TIMER -> {
                long due = memory[m];
                if (values[node.in[0]] == 0) {
                    // Off: no wake, and the next interval counts from when it is on again.
                    memory[m] = 0;
                    yield false;
                }
                if (due == 0 || due > gameTime + node.number) {
                    // Just on (or its interval was shortened by an edit): the first one fires an interval from now.
                    memory[m] = gameTime + node.number;
                    yield false;
                }
                if (due > gameTime) {
                    yield false;
                }
                fire(out);
                // A late run fires once and counts the next interval from now: never a burst to catch up.
                long next = due + node.number;
                memory[m] = next > gameTime ? next : gameTime + node.number;
                yield true;
            }
            case GRAPH_START -> {
                if (starting) {
                    fire(out);
                    yield true;
                }
                yield false;
            }
            case DAYTIME_CHANGES -> {
                long state = (watchValue[node.watch] & 1) != 0 ? Checks.YES : Checks.NO;
                long was = memory[m];
                boolean changed = set(out + 2, state == Checks.YES ? 1 : 0);
                if (state == was) {
                    yield changed;
                }
                memory[m] = state;
                if (was == 0) {
                    yield changed;
                }
                fire(state == Checks.YES ? out : out + 1);
                yield true;
            }
            case WEATHER_CHANGES -> {
                long weather = Math.clamp(watchValue[node.watch], 0, 2);
                yield changeEvent(node, weather + 1, weather);
            }
            case DAYTIME -> {
                long packed = watchValue[node.watch];
                boolean changed = set(out, packed & 1);
                yield set(out + 1, Math.max(0, packed >> 1)) || changed;
            }
            case WEATHER -> {
                long weather = Math.clamp(watchValue[node.watch], 0, 2);
                boolean changed = set(out, weather);
                yield set(out + 1, weather > 0 ? 1 : 0) || changed;
            }
            case MATH -> {
                yield set(out, math(node, number(node, 0), number(node, 1)));
            }
            case BETWEEN -> {
                long value = values[node.in[0]];
                long low = values[node.in[1]];
                long high = values[node.in[2]];
                if (low > high) {
                    long swap = low;
                    low = high;
                    high = swap;
                }
                boolean aboveLow = (node.flags & CompiledNode.INCLUDE_LOW) != 0 ? value >= low : value > low;
                boolean belowHigh = (node.flags & CompiledNode.INCLUDE_HIGH) != 0 ? value <= high : value < high;
                yield set(out, aboveLow && belowHigh ? 1 : 0);
            }
            case SELECT -> {
                yield set(out, values[node.in[0]] != 0 ? values[node.in[1]] : values[node.in[2]]);
            }
            case XOR -> {
                yield set(out, (values[node.in[0]] != 0) != (values[node.in[1]] != 0) ? 1 : 0);
            }
            case TOGGLE -> {
                boolean flip = fired(node, 0);
                if (fired(node, 1)) {
                    memory[m] = 0;
                } else if (flip) {
                    memory[m] = memory[m] != 0 ? 0 : 1;
                }
                yield set(out, memory[m]);
            }
            case EDGE -> {
                long state = values[node.in[0]] != 0 ? Checks.YES : Checks.NO;
                long was = memory[m];
                if (state == was) {
                    yield false;
                }
                memory[m] = state;
                // 0 is "not looked yet": the first look fires nothing, so a load does not fire again either.
                if (was == 0) {
                    yield false;
                }
                fire(state == Checks.YES ? out : out + 1);
                yield true;
            }
            case STATS -> stats(node, gameTime);
            case CHANGE_RATE -> {
                long value = number(node, 0);
                long lastTime = memory[m + RATE_TIME];
                boolean take = wired(node, 1) ? fired(node, 1) : lastTime == 0 || value != memory[m + RATE_LAST];
                if (take) {
                    if (lastTime == 0) {
                        memory[m + RATE_VALUE] = 0;
                    } else if (gameTime > lastTime - 1) {
                        long ticks = gameTime - (lastTime - 1);
                        long diff = Math.clamp(value - memory[m + RATE_LAST], -SAFE, SAFE);
                        long rate = diff / ticks * NodeTypes.TICKS_PER_SECOND
                                + diff % ticks * NodeTypes.TICKS_PER_SECOND / ticks;
                        memory[m + RATE_VALUE] = Math.clamp(rate, -SettingSpec.MAX_NUMBER, SettingSpec.MAX_NUMBER);
                    }
                    memory[m + RATE_LAST] = value;
                    memory[m + RATE_TIME] = gameTime + 1;
                }
                yield set(out, memory[m + RATE_VALUE]);
            }
            case PULSE_REDSTONE -> {
                long due = memory[m];
                if (due != 0 && due <= gameTime) {
                    memory[m] = 0;
                    due = 0;
                    emit(node, 0);
                }
                if (fired(node, 0)) {
                    if (due != 0 && node.mode == 1) {
                        trace.add(node.id, LogicLang.WHY_PULSE_ON, due - gameTime, node.number);
                    } else {
                        // A new pulse, or one started again: on (again) and off once its ticks have passed.
                        memory[m] = gameTime + node.number;
                        long strength = Math.clamp(values[node.in[1]], 0, 15);
                        memory[m + 1] = strength;
                        // Strength + 1, so a pulse of strength 0 is still told apart from the end of a pulse (0).
                        emit(node, strength + 1);
                    }
                }
                yield false;
            }
            case COOLDOWN -> {
                if (!fired(node, 0)) {
                    yield false;
                }
                long last = memory[m];
                if (last != 0 && gameTime < last - 1 + node.number) {
                    trace.add(node.id, LogicLang.WHY_COOLDOWN, last - 1 + node.number - gameTime, node.number);
                    yield false;
                }
                memory[m] = gameTime + 1;
                fire(out);
                yield true;
            }
        };
    }

    /** Number input {@code port} of {@code node}, kept within the number range. */
    private long number(CompiledNode<K> node, int port) {
        return Math.clamp(values[node.in[port]], -SettingSpec.MAX_NUMBER, SettingSpec.MAX_NUMBER);
    }

    /** Whether a wire goes into input {@code port}: unwired inputs read value slots past the outputs. */
    private boolean wired(CompiledNode<K> node, int port) {
        return node.in[port] < graph.outputSlots;
    }

    /** Math node {@code node} on {@code a} and {@code b} (each within the number range); clamped to it. */
    private long math(CompiledNode<K> node, long a, long b) {
        long result = switch (node.mode) {
            case 0 -> a + b;
            case 1 -> a - b;
            case 2 -> {
                long high = Math.multiplyHigh(a, b);
                long low = a * b;
                // The product does not fit a long when the high half is more than the low half's sign.
                yield high == (low >> 63) ? low : (high < 0 ? Long.MIN_VALUE : Long.MAX_VALUE);
            }
            case 3, 6 -> {
                if (b == 0) {
                    trace.add(node.id, LogicLang.WHY_DIVIDE_ZERO, a, 0);
                    yield 0;
                }
                yield node.mode == 3 ? a / b : Math.floorMod(a, b);
            }
            case 4 -> Math.min(a, b);
            default -> Math.max(a, b);
        };
        return Math.clamp(result, -SettingSpec.MAX_NUMBER, SettingSpec.MAX_NUMBER);
    }

    /**
     * A statistics node: takes a sample when "sample" fired (unwired: when the value changed), then sets average,
     * lowest and highest over its window. A seconds window keeps one wake for when its oldest sample leaves it. With no
     * sample in the window, all three are the value now. Allocates nothing; at most {@link NodeTypes#STATS_RING} steps.
     */
    private boolean stats(CompiledNode<K> node, long gameTime) {
        int m = node.mem;
        long value = number(node, 0);
        int ring = NodeTypes.STATS_RING;
        // Clamped, so memory loaded from a damaged save cannot point outside the ring.
        int count = (int) Math.clamp(memory[m + STATS_COUNT], 0, ring);
        int head = (int) Math.floorMod(memory[m + STATS_HEAD], (long) ring);
        int newest = Math.floorMod(head - 1, ring);
        boolean take = wired(node, 1) ? fired(node, 1) : count == 0 || value != memory[m + STATS_VALUES + newest];
        if (take) {
            memory[m + STATS_VALUES + head] = value;
            memory[m + STATS_TIMES + head] = gameTime;
            head = (head + 1) % ring;
            count = Math.min(count + 1, ring);
            memory[m + STATS_HEAD] = head;
            memory[m + STATS_COUNT] = count;
        }
        boolean bySamples = node.mode == 0;
        int window = bySamples ? (int) Math.min(node.number, count) : count;
        long since = gameTime - node.number;
        int used = 0;
        long quotient = 0;
        long remainder = 0;
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        long oldest = 0;
        // First pass counts the samples in the window, newest first, so the average divides by the right number.
        for (int i = 0; i < window; i++) {
            int at = Math.floorMod(head - 1 - i, ring);
            if (!bySamples && memory[m + STATS_TIMES + at] <= since) {
                break;
            }
            used++;
            oldest = memory[m + STATS_TIMES + at];
        }
        for (int i = 0; i < used; i++) {
            long sample = memory[m + STATS_VALUES + Math.floorMod(head - 1 - i, ring)];
            quotient += sample / used;
            remainder += sample % used;
            min = Math.min(min, sample);
            max = Math.max(max, sample);
        }
        memory[m + STATS_DUE] = !bySamples && used > 0 ? oldest + node.number : 0;
        if (used == 0) {
            min = value;
            max = value;
        }
        long average = used == 0 ? value : quotient + remainder / used;
        int out = node.out;
        boolean changed = set(out, average);
        changed |= set(out + 1, min);
        return set(out + 2, max) || changed;
    }

    /**
     * A wait-until node: held events whose timeout passed leave through "gave up" (one event for all of them); while
     * the condition is yes the oldest held event leaves through "let through", one per run, and the node runs again
     * next tick for the next one; a new event passes at once when the condition is yes and none is held, else it is
     * held, or dropped when the node holds its most. Memory: the count, then each held event's timeout tick (0: none),
     * oldest first. Allocates nothing; at most {@link NodeTypes#MAX_HELD} steps.
     */
    private boolean waitUntil(CompiledNode<K> node, long gameTime) {
        int m = node.mem;
        int out = node.out;
        int held = (int) Math.clamp(memory[m], 0, NodeTypes.MAX_HELD);
        int most = (int) Math.clamp(node.upper, 1, NodeTypes.MAX_HELD);
        boolean changed = false;
        int kept = 0;
        boolean gaveUp = false;
        for (int i = 0; i < held; i++) {
            long timeout = memory[m + 1 + i];
            if (timeout != 0 && timeout <= gameTime) {
                gaveUp = true;
            } else {
                memory[m + 1 + kept++] = timeout;
            }
        }
        if (gaveUp) {
            fire(out + 1);
            changed = true;
        }
        int count = kept;
        boolean yes = values[node.in[1]] != 0;
        boolean passed = false;
        if (yes && count > 0) {
            for (int i = 1; i < count; i++) {
                memory[m + i] = memory[m + 1 + i];
            }
            count--;
            fire(out);
            passed = true;
            changed = true;
        }
        if (fired(node, 0)) {
            if (yes && !passed) {
                fire(out);
                passed = true;
                changed = true;
            } else if (count < most) {
                memory[m + 1 + count] = node.number > 0 ? gameTime + node.number : 0;
                count++;
            } else {
                trace.add(node.id, LogicLang.WHY_WAIT_FULL, count, 0);
            }
        }
        if (yes && count > 0) {
            // More are held: the next one leaves next run.
            rerun = true;
            nextDirty[current] = true;
        }
        for (int i = count; i < held; i++) {
            memory[m + 1 + i] = 0;
        }
        memory[m] = count;
        return set(out + 2, count) || changed;
    }

    /**
     * A step sequence ({@link Sequences}): moves at most one step per run, by reset, then the lowest "go to" input that
     * is yes, then the current step's "go on" input, then its time limit. Entering a step fires its "entered" event,
     * sets its time limit's due tick (one scheduled wake) and asks for the next run, which looks at the new step's own
     * inputs; so a chain of yes conditions moves one step per tick and never loops within a run, and stops after one
     * round until an input changes (a "go on" input counts when it turned yes, or once right after entering its step).
     * Before its first run (memory 0) it enters step 1, or the step a "go to" input holds; a step past the count (after
     * an edit made it shorter) starts again the same way. Memory: the step, the due tick, the "go on" inputs last seen
     * and the chain length ({@link Sequences}). Allocates nothing.
     */
    private boolean sequence(CompiledNode<K> node, long gameTime) {
        int m = node.mem;
        int out = node.out;
        int steps = (int) node.number;
        long step = memory[m + Sequences.MEM_STEP];
        boolean reset = fired(node, 0);
        int held = 0;
        for (int k = 1; k <= steps; k++) {
            if (values[node.in[Sequences.goIndex(k)]] != 0) {
                held = k;
                break;
            }
        }
        // Which "go on" inputs are yes now; one counts when it turned yes since the last look, or once on entering.
        long yes = 0;
        for (int k = 1; k <= steps; k++) {
            if (values[node.in[Sequences.nextIndex(k)]] != 0) {
                yes |= 1L << (k - 1);
            }
        }
        long seen = memory[m + Sequences.MEM_SEEN];
        boolean entering = (seen & Sequences.ENTERING) != 0;
        long chain = memory[m + Sequences.MEM_CHAIN];
        memory[m + Sequences.MEM_SEEN] = yes;
        int target = 0;
        boolean timeUp = false;
        boolean chained = false;
        if (step < 1 || step > steps) {
            target = held != 0 ? held : 1;
        } else if (reset) {
            target = 1;
        } else if (held != 0) {
            // Held where it is (or moved there): the step's own input and time limit wait.
            target = held != step ? held : 0;
        } else if ((yes & 1L << (step - 1)) != 0 && ((seen & 1L << (step - 1)) == 0 || (entering && chain < steps))) {
            // Turned yes, or already yes on entering; a whole round of the latter waits for an input to change.
            target = (int) step % steps + 1;
            chained = (seen & 1L << (step - 1)) != 0;
        } else {
            long limit = node.table[(int) step - 1];
            long due = memory[m + Sequences.MEM_DUE];
            if (limit == 0) {
                // No limit (any more, after an edit): no wake.
                memory[m + Sequences.MEM_DUE] = 0;
            } else if (due == 0 || due > gameTime + limit) {
                // A limit set or shortened by an edit counts from now.
                memory[m + Sequences.MEM_DUE] = gameTime + limit;
            } else if (due <= gameTime) {
                target = (int) step % steps + 1;
                timeUp = true;
            }
        }
        if (target == 0) {
            return set(out, step);
        }
        if (step < 1 || step > steps) {
            trace.add(node.id, LogicLang.WHY_STEP_START, target, 0);
        } else {
            trace.add(node.id, LogicLang.WHY_STEP_MOVED, step, target);
        }
        memory[m + Sequences.MEM_STEP] = target;
        memory[m + Sequences.MEM_SEEN] = yes | Sequences.ENTERING;
        memory[m + Sequences.MEM_CHAIN] = chained ? chain + 1 : 0;
        long limit = node.table[target - 1];
        memory[m + Sequences.MEM_DUE] = limit > 0 ? gameTime + limit : 0;
        set(out, target);
        if (timeUp) {
            fire(out + 1);
        }
        fire(out + Sequences.enteredIndex(target));
        // The next run looks at the new step's inputs, which may already say to go on.
        rerun = true;
        nextDirty[current] = true;
        return true;
    }

    /**
     * The item {@code node} works on: the item of the running pass for a node fed by a For each's "item", the call's
     * item for a node fed by a parameter in a call branch, the missing item of this run for a node fed by a
     * crafting-job-failed node's "missing item" (null in a run where it did not fire), else its own.
     */
    @SuppressWarnings("unchecked") // pass and node items only hold items of the graph, which are K
    private @Nullable K itemOf(CompiledNode<K> node) {
        if (node.eachItem) {
            return node.param >= 0 ? (K) passItems[node.param] : currentItem;
        }
        int from = node.itemFrom;
        if (from >= 0) {
            return nodeItemRun[from] == run ? (K) nodeItem[from] : null;
        }
        return node.item;
    }

    /**
     * Queues a call from another rule (M7L2 row 19): the next run runs the call branch once for it, with item parameter
     * {@code itemParam} set to {@code item} and number parameter {@code numberParam} to {@code number} (-1: not
     * filled), the other parameters at their own values. Calls queued before a run each get their pass, in order; past
     * {@link #MAX_CALLS} waiting, a call is refused. Only for a {@link CompiledGraph#callable()} graph. Returns false
     * when refused. Allocates only while its arrays grow.
     */
    public boolean call(int itemParam, @Nullable K item, int numberParam, long number) {
        int owner = graph.callOwner;
        if (owner < 0 || callCount >= MAX_CALLS) {
            return false;
        }
        if (callCount == callItem.length) {
            int size = Math.max(4, callCount * 2);
            callItem = Arrays.copyOf(callItem, size);
            callItemParam = Arrays.copyOf(callItemParam, size);
            callNumberParam = Arrays.copyOf(callNumberParam, size);
            callNumber = Arrays.copyOf(callNumber, size);
        }
        boolean itemFits = itemParam >= 0 && itemParam < graph.params.size()
                && graph.params.kinds[itemParam] == Parameters.ITEM && item != null;
        boolean numberFits = numberParam >= 0 && numberParam < graph.params.size()
                && graph.params.kinds[numberParam] == Parameters.NUMBER;
        callItemParam[callCount] = itemFits ? itemParam : -1;
        callItem[callCount] = itemFits ? item : null;
        callNumberParam[callCount] = numberFits ? numberParam : -1;
        callNumber[callCount] = Math.clamp(number, -SettingSpec.MAX_NUMBER, SettingSpec.MAX_NUMBER);
        callCount++;
        dirty[owner] = true;
        wanted = true;
        return true;
    }

    /** Calls waiting for the next run. */
    public int callsWaiting() {
        return callCount;
    }

    /**
     * Forgets the events and calls waiting for the next run, so a rule that resumes after a debugging pause does not
     * act on what happened while it was paused. Changed values stay marked: the next run reads them as they are now.
     */
    public void dropWaiting() {
        Arrays.fill(watchSignal, false);
        Arrays.fill(signalAmount, 0);
        Arrays.fill(signalItem, null);
        Arrays.fill(signalText, "");
        Arrays.fill(callItem, null);
        callCount = 0;
    }

    /**
     * Turns on or off keeping which nodes each run evaluates ({@link #evaluatedInLastRun}), for the editor's debugging
     * view while it is open. Off by default; off costs nothing per node.
     */
    public void trackEvaluated(boolean on) {
        if (!on) {
            evaluatedIn = null;
        } else if (evaluatedIn == null) {
            evaluatedIn = new long[nodes.length];
        }
    }

    /** Whether the node at evaluation {@code position} ran in the last run; false while tracking is off. */
    public boolean evaluatedInLastRun(int position) {
        long[] seen = evaluatedIn;
        return seen != null && run > 0 && seen[position] == run;
    }

    /** How many value slots the graph has ({@link #value}). */
    public int slotCount() {
        return values.length;
    }

    /**
     * A call branch's "Run by another rule" node (M7L2 row 19): runs the branch once per waiting call, oldest first,
     * with the parameters set to the call's values, then puts the parameters back. Shares the run's item limit with For
     * each nodes and stops when the run's cost reaches the checks the team had left or its actions the action points
     * the team had left; calls left over wait for the next run. Allocates nothing once its arrays have grown.
     */
    private boolean calls(CompiledNode<K> node, LogicContext<K> context, long gameTime) {
        if (callCount == 0) {
            return false;
        }
        if (eachLeft < 0) {
            eachLeft = Math.clamp(context.maxEachItems(), 1, ForEach.HARD_MAX_ITEMS);
        }
        CompiledGraph.Params params = graph.params;
        if (passItems.length < params.size()) {
            passItems = new Object[params.size()];
        }
        long left = context.checksLeft();
        long pointsLeft = context.actionPointsLeft();
        int queuedBefore = eachOrderCount;
        int served = 0;
        boolean capped = false;
        boolean broke = false;
        boolean noPoints = false;
        int self = current;
        trace.mute(true);
        iterating = true;
        try {
            for (int b : node.body) {
                dirty[b] = false;
            }
            while (served < callCount) {
                if (eachLeft == 0) {
                    capped = true;
                    break;
                }
                if (cost >= left) {
                    broke = true;
                    break;
                }
                if (points >= pointsLeft) {
                    noPoints = true;
                    break;
                }
                eachLeft--;
                for (int k = 0; k < params.size(); k++) {
                    values[params.slots[k]] = k == callNumberParam[served] ? callNumber[served] : params.numbers[k];
                    passItems[k] = k == callItemParam[served] ? callItem[served] : params.items[k];
                }
                served++;
                for (int slot : node.bodyEvents) {
                    values[slot] = 0;
                }
                fire(node.out);
                // The parameters may differ from the last call: the whole branch runs again.
                markAll(node.body, dirty);
                body(node, context, gameTime);
            }
        } finally {
            current = self;
            iterating = false;
            trace.mute(false);
            flushReadWhy();
            for (int k = 0; k < params.size(); k++) {
                values[params.slots[k]] = params.numbers[k];
                passItems[k] = null;
            }
        }
        // Calls served leave the queue; the rest wait for the next run.
        int rest = callCount - served;
        System.arraycopy(callItemParam, served, callItemParam, 0, rest);
        System.arraycopy(callItem, served, callItem, 0, rest);
        System.arraycopy(callNumberParam, served, callNumberParam, 0, rest);
        System.arraycopy(callNumber, served, callNumber, 0, rest);
        Arrays.fill(callItem, rest, callCount, null);
        callCount = rest;
        if (rest > 0) {
            rerun = true;
            nextDirty[self] = true;
        }
        trace.add(node.id, LogicLang.WHY_CALLS, served, eachOrderCount - queuedBefore);
        if (capped) {
            trace.add(node.id, LogicLang.WHY_EACH_CAP, served,
                    Math.clamp(context.maxEachItems(), 1, ForEach.HARD_MAX_ITEMS));
        } else if (broke) {
            trace.add(node.id, LogicLang.WHY_EACH_BUDGET, served, 0);
        } else if (noPoints) {
            trace.add(node.id, LogicLang.WHY_EACH_POINTS, served, 0);
        }
        return true;
    }

    /**
     * A For each node ({@link ForEach}): when "when" fired, gathers the items of its source (a tag's items through the
     * context, the list's entries with tags in it standing for their items, or the labelled stock keepers' items),
     * drops repeats, and runs its branch once per item in evaluation order, with "each" fired and the item handed to
     * the nodes that read "item". Each pass clears the branch's events first, so an event of one item never counts for
     * the next. Stops at the run's item limit, when the run's cost reaches the checks the team had left, or when its
     * actions reach the action points the team had left; then sets "items checked", fires "done" and adds one why line
     * for all passes. Allocates nothing once its lists have grown.
     */
    private boolean forEach(CompiledNode<K> node, LogicContext<K> context, long gameTime) {
        if (!fired(node, 0)) {
            return false;
        }
        int out = node.out;
        if (eachLeft < 0) {
            eachLeft = Math.clamp(context.maxEachItems(), 1, ForEach.HARD_MAX_ITEMS);
        }
        // One past the limit, so the why line can say that more were left.
        int most = eachLeft + 1;
        List<K> items = eachItems;
        items.clear();
        // A new round of the seen table: what an earlier For each gathered counts as unseen again.
        seenRound++;
        switch (node.mode) {
            case ForEach.SOURCE_TAG -> {
                K tag = node.item;
                if (tag != null) {
                    cost += READ_COST;
                    gather(context, tag, most);
                }
            }
            case ForEach.SOURCE_LIST -> {
                for (int i = 0; i < node.items.size() && items.size() < most; i++) {
                    gather(context, node.items.get(i), most);
                }
            }
            default -> {
                cost += READ_COST;
                eachScratch.clear();
                context.labelItems(node.label, eachScratch, most);
                keepNew(most);
            }
        }
        long left = context.checksLeft();
        long pointsLeft = context.actionPointsLeft();
        int queuedBefore = eachOrderCount;
        int checked = 0;
        boolean capped = false;
        boolean broke = false;
        boolean noPoints = false;
        int self = current;
        trace.mute(true);
        iterating = true;
        try {
            for (int b : node.body) {
                dirty[b] = false;
            }
            for (int i = 0; i < items.size(); i++) {
                if (eachLeft == 0) {
                    capped = true;
                    break;
                }
                if (cost >= left) {
                    broke = true;
                    break;
                }
                if (points >= pointsLeft) {
                    noPoints = true;
                    break;
                }
                eachLeft--;
                checked++;
                pass(node, items.get(i), i, context, gameTime);
            }
        } finally {
            // Also when a node throws: later runs must not send their actions to the per-item queue.
            current = self;
            iterating = false;
            currentItem = null;
            trace.mute(false);
            flushReadWhy();
        }
        set(out + ForEach.OUT_CHECKED, checked);
        fire(out + ForEach.OUT_DONE);
        trace.add(node.id, LogicLang.WHY_EACH, checked, eachOrderCount - queuedBefore);
        if (capped) {
            trace.add(node.id, LogicLang.WHY_EACH_CAP, checked,
                    Math.clamp(context.maxEachItems(), 1, ForEach.HARD_MAX_ITEMS));
        } else if (broke) {
            trace.add(node.id, LogicLang.WHY_EACH_BUDGET, checked, 0);
        } else if (noPoints) {
            trace.add(node.id, LogicLang.WHY_EACH_POINTS, checked, 0);
        }
        return true;
    }

    /** One pass of For each {@code node} for {@code item}, the {@code index}th: its branch runs for the item. */
    private void pass(CompiledNode<K> node, K item, int index, LogicContext<K> context, long gameTime) {
        int out = node.out;
        currentItem = item;
        for (int slot : node.bodyEvents) {
            values[slot] = 0;
        }
        values[out + ForEach.OUT_ITEM] = index + 1L;
        fire(out + ForEach.OUT_EACH);
        markAll(node.entry, dirty);
        body(node, context, gameTime);
    }

    /** Runs the branch of For each or call node {@code node} once, from the nodes its pass marked. */
    private void body(CompiledNode<K> node, LogicContext<K> context, long gameTime) {
        for (int b : node.body) {
            // A compare fires "turned yes" or "turned no" for every item, also one whose count equals the last.
            dirty[b] |= nodes[b].op == Op.COMPARE;
        }
        for (int b : node.body) {
            if (!dirty[b]) {
                continue;
            }
            dirty[b] = false;
            CompiledNode<K> inner = nodes[b];
            cost += inner.type.cost();
            current = b;
            if (evaluate(inner, context, gameTime)) {
                markAll(inner.down, dirty);
                if (inner.lateDown.length > 0) {
                    markAll(inner.lateDown, nextDirty);
                    rerun = true;
                }
            }
        }
    }

    /** Adds the items {@code key} stands for (a tag's items, or the item) to the run's list, without repeats. */
    private void gather(LogicContext<K> context, K key, int most) {
        eachScratch.clear();
        // Room for repeats of items the list holds already.
        context.eachItem(key, eachScratch, most + eachItems.size());
        keepNew(most);
    }

    /** Moves the scratch list's items the run's list does not hold yet into it, up to {@code most}. */
    private void keepNew(int most) {
        List<K> items = eachItems;
        for (int i = 0; i < eachScratch.size() && items.size() < most; i++) {
            K item = eachScratch.get(i);
            if (firstSeen(item)) {
                items.add(item);
            }
        }
        eachScratch.clear();
    }

    /**
     * Whether {@code item} is new to the For each gathering now ({@link #seenRound}), marking it seen: one table probe,
     * so gathering stays linear in the items. The table is made at the first For each and reused.
     */
    private boolean firstSeen(K item) {
        if (seenKey.length == 0) {
            seenKey = new Object[SEEN_SIZE];
            seenMark = new long[SEEN_SIZE];
        }
        int mask = SEEN_SIZE - 1;
        int slot = spread(item.hashCode()) & mask;
        while (seenMark[slot] == seenRound) {
            if (item.equals(seenKey[slot])) {
                return false;
            }
            slot = (slot + 1) & mask;
        }
        seenMark[slot] = seenRound;
        seenKey[slot] = item;
        return true;
    }

    /** For change events: fires when {@code state} differs from the remembered one, but not on the first look. */
    private boolean changeEvent(CompiledNode<K> node, long state, long output) {
        long was = memory[node.mem];
        boolean changed = set(node.out + 1, output);
        if (state == was) {
            return changed;
        }
        memory[node.mem] = state;
        if (was != 0) {
            fire(node.out);
            changed = true;
        }
        return changed;
    }

    private static <K> long limit(CompiledNode<K> node, long state) {
        return state == Checks.YES && node.mode != Checks.BETWEEN && node.mode != Checks.EQUAL
                ? node.switchBack
                : node.threshold;
    }

    /**
     * {@code part} of {@code whole} in whole percent, rounded down and kept within 0 to 100; 0 when {@code whole} is 0
     * (an empty network, a label no device carries). Both are at least 0; no overflow for any long.
     */
    public static long percent(long part, long whole) {
        if (whole <= 0 || part <= 0) {
            return 0;
        }
        if (part >= whole) {
            return 100;
        }
        // part < whole here, so a part too large to multiply has a whole of at least 100.
        return part <= Long.MAX_VALUE / 100 ? part * 100 / whole : Math.min(99, part / (whole / 100));
    }

    /**
     * Runs a script node ({@link ScriptNodes}). A script that throws stops the run: {@link #scriptFailedNode} and
     * {@link #scriptFailure} say which and why. Script code allocates as it likes; this adds nothing.
     */
    private boolean script(CompiledNode<K> node, long gameTime) {
        ScriptNodeLogic logic = node.type.script();
        if (logic == null) {
            // A missing script's stand-in never compiles, so it never runs.
            return false;
        }
        Script context = scriptContext;
        context.node = node;
        context.time = gameTime;
        context.changed = false;
        try {
            logic.evaluate(context);
        } catch (RuntimeException e) {
            // Any failure of pack code (a script error, a wrong port name) pauses this graph, never the server.
            scriptFailedNode = node.id;
            String message = e.getMessage();
            scriptFailure = message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
            trace.add(node.id, LogicLang.WHY_SCRIPT_FAILED, 0, 0);
        } catch (StackOverflowError e) {
            // Endless recursion in a script unwinds here with the stack free again, so it is safe to go on; errors
            // that leave the JVM unsure (out of memory, linkage) are not caught.
            scriptFailedNode = node.id;
            scriptFailure = "The script called itself too deeply (stack overflow)";
            trace.add(node.id, LogicLang.WHY_SCRIPT_FAILED, 0, 0);
        } finally {
            context.node = null;
        }
        return context.changed;
    }

    /**
     * {@link CrossingBehaviour#evaluate} without the calls through the node's context, for a crossing on a graph watch
     * ({@link CompiledNode.Behaving#crossing}): the same outputs, memory, event and why line.
     */
    private boolean cross(CompiledNode<K> node, CompiledNode.Behaving behaving) {
        int out = node.out;
        long current = watchValue[behaving.watches[0]];
        boolean changed = set(out + CrossingBehaviour.VALUE_OUT,
                Math.clamp(current, -SettingSpec.MAX_NUMBER, SettingSpec.MAX_NUMBER));
        int m = node.mem;
        long was = memory[m];
        long state = Checks.state(behaving.crossMode, current, behaving.crossThreshold, behaving.crossSwitchBack, 0,
                was);
        // The yes/no follows the state on every run, so after a load it shows the remembered state.
        changed |= set(out + CrossingBehaviour.PAST, state == Checks.YES ? 1 : 0);
        if (state == was) {
            trace.add(node.id, LogicLang.WHY_STILL, current,
                    state == Checks.YES ? behaving.crossSwitchBack : behaving.crossThreshold);
            return changed;
        }
        memory[m] = state;
        if (state == Checks.YES) {
            fire(out + CrossingBehaviour.CROSSED);
            changed = true;
        }
        return changed;
    }

    /** The id of the script node that failed in the last run, or -1 when none did. */
    public int scriptFailedNode() {
        return scriptFailedNode;
    }

    /** The failed script node's error message from the last run; empty when none failed. */
    public String scriptFailure() {
        return scriptFailure;
    }

    /**
     * Runs a behaviour node ({@link Op#BEHAVIOUR}): Storage's network nodes and other mods' nodes. A behaviour that
     * throws stops the run like a failing script: {@link #scriptFailedNode} and {@link #scriptFailure} say which and
     * why, and nothing the run asked for is carried out. Adds no allocation of its own.
     */
    private boolean behave(CompiledNode<K> node, long gameTime) {
        CompiledNode.Behaving behaving = node.behaving;
        if (behaving == null) {
            return false;
        }
        if (behaving.crossing) {
            return cross(node, behaving);
        }
        NodeRun context = nodeRun;
        context.bind(node, current);
        context.time = gameTime;
        try {
            behaving.behaviour.evaluate(context);
            context.endLists();
        } catch (RuntimeException e) {
            context.endLists();
            // A failing behaviour (another mod's bug, a wrong port name) pauses this graph, never the server.
            scriptFailedNode = node.id;
            String message = e.getMessage();
            scriptFailure = message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
            trace.add(node.id, LogicLang.WHY_SCRIPT_FAILED, 0, 0);
        } finally {
            context.unbind();
        }
        return context.changed;
    }

    /**
     * What a behaviour node sees ({@link NodeContext}): its inputs, settings, outputs, memory and watches by name and
     * index, bound to one node at a time. One per evaluator; name lookups walk the node's few ports and settings, and
     * nothing here allocates but {@link #key} for an item that came while the rule runs.
     */
    private final class NodeRun implements NodeContext, HostedNode {
        /*
         * The node the context was last bound to. Kept after its call (only active says whether a call is under way),
         * and written only when another node binds: reference stores cost a GC barrier, and a rule's behaviour nodes
         * are often the same one over and over (matters checks, a lone crossing).
         */
        private @Nullable CompiledNode<K> node;
        private CompiledNode.@Nullable Behaving behaving;
        private boolean active;
        /** The bound node's evaluation position. */
        private int position;
        long time;
        boolean changed;
        /** The context of the run in progress (or the last one); its services are the host's. */
        @Nullable
        LogicContext<K> host;
        /** The list slots the bound node started writing in this call; {@link #endLists} finishes them. */
        private final int[] writing = new int[LogicNodeType.MAX_BEHAVIOUR_PORTS];
        private int writingCount;

        void bind(CompiledNode<K> bound, int at) {
            if (node != bound) {
                node = bound;
                behaving = bound.behaving;
            }
            active = true;
            position = at;
            changed = false;
            writingCount = 0;
        }

        /** Finishes the lists the node wrote; a list that came out different counts as a change. */
        void endLists() {
            for (int i = 0; i < writingCount; i++) {
                int slot = writing[i];
                if (objects[slot] instanceof LiveList list && list.end()) {
                    values[slot]++;
                    changed = true;
                }
            }
            writingCount = 0;
        }

        void unbind() {
            active = false;
        }

        /** The exception for an index past the bound node's ports, watches or memory. */
        private static IllegalArgumentException outside(String what, int index, int size) {
            return new IllegalArgumentException(
                    what + " " + index + " is outside 0 to " + (size - 1) + " of this node");
        }

        private CompiledNode<K> node() {
            CompiledNode<K> bound = node;
            if (bound == null || !active) {
                throw new IllegalStateException("A node's context was used outside its run");
            }
            return bound;
        }

        private CompiledNode.Behaving behaving() {
            CompiledNode.Behaving bound = behaving;
            if (bound == null || !active) {
                throw new IllegalStateException("A node's context was used outside its run");
            }
            return bound;
        }

        /** The index of input {@code name} of type {@code type}; -1 when the node has no input of that name. */
        private int input(String name, PortType type) {
            CompiledNode.Behaving bound = behaving();
            int i = CompiledNode.Behaving.find(bound.inputNames, name);
            if (i >= 0 && bound.inputs[i].type() != type) {
                throw new IllegalArgumentException(
                        "The input " + name + " is a " + bound.inputs[i].type().id() + ", not a " + type.id());
            }
            return i;
        }

        private int output(String name, PortType type) {
            CompiledNode.Behaving bound = behaving();
            int i = CompiledNode.Behaving.find(bound.outputNames, name);
            if (i < 0) {
                throw new IllegalArgumentException("This node has no output called " + name);
            }
            if (bound.outputs[i].type() != type) {
                throw new IllegalArgumentException(
                        "The output " + name + " is a " + bound.outputs[i].type().id() + ", not a " + type.id());
            }
            return i;
        }

        /** The index of setting {@code name}; -1 when the node has none of that name. */
        private int setting(String name) {
            return CompiledNode.Behaving.find(behaving().settingNames, name);
        }

        private int settingOf(String name, String what) {
            int s = setting(name);
            if (s < 0) {
                throw new IllegalArgumentException("This node has no " + what + " called " + name);
            }
            return s;
        }

        /** The graph's watch index of the bound node's watch {@code watch}, or -1 for one read while the rule runs. */
        private int watchSlot(int watch) {
            int[] at = behaving().watches;
            if (watch < 0 || watch >= at.length) {
                throw outside("Watch", watch, at.length);
            }
            return at[watch];
        }

        @Override
        public LogicNodeType type() {
            return behaving().api;
        }

        @Override
        public Object prepared() {
            return behaving().prepared;
        }

        @Override
        public long gameTime() {
            return time;
        }

        @Override
        public <T> Optional<T> service(Class<T> type) {
            // Only the host's read services: a node acts through act(), never by calling the host directly.
            LogicContext<K> context = host;
            return context == null ? Optional.empty() : context.readService(type);
        }

        @Override
        public boolean isWired(String name) {
            CompiledNode<K> bound = node();
            Port[] ports = behaving().inputs;
            for (int i = 0; i < ports.length; i++) {
                if (ports[i].name().equals(name)) {
                    // A fixed input (item, label) has no slot; it counts as wired when a wire comes in.
                    return bound.in[i] >= 0 ? wired(bound, i) : !behaving().inputLabels[i].isEmpty();
                }
            }
            throw new IllegalArgumentException("This node has no input called " + name);
        }

        @Override
        public long number(String name) {
            int p = inputOrSetting(name, PortType.NUMBER);
            if (p >= 0) {
                return LogicEvaluator.this.number(node(), p);
            }
            return behaving().numbers[-1 - p];
        }

        @Override
        public boolean yes(String name) {
            int p = inputOrSetting(name, PortType.YES_NO);
            if (p >= 0) {
                return values[node().in[p]] != 0;
            }
            return behaving().numbers[-1 - p] != 0;
        }

        /**
         * Input {@code name} of {@code type} (its index), else its setting ({@code -1 - index}); an input wins over a
         * same-named setting. The constants a behaviour passes are usually the very instances its type declared, so one
         * identity pass finds them; text equality is the fallback.
         */
        @SuppressWarnings({"ReferenceEquality", "StringEquality"}) // identity first on purpose; equals follows
        private int inputOrSetting(String name, PortType type) {
            CompiledNode.Behaving bound = behaving();
            String[] inputs = bound.inputNames;
            for (int i = 0; i < inputs.length; i++) {
                if (inputs[i] == name) {
                    return checked(bound, i, name, type);
                }
            }
            String[] settings = bound.settingNames;
            for (int s = 0; s < settings.length; s++) {
                if (settings[s] == name && !bound.shadowed[s]) {
                    return -1 - s;
                }
            }
            int i = CompiledNode.Behaving.find(inputs, name);
            if (i >= 0) {
                return checked(bound, i, name, type);
            }
            return -1 - settingOf(name, type.id() + " input or setting");
        }

        private int checked(CompiledNode.Behaving bound, int input, String name, PortType type) {
            if (bound.inputs[input].type() != type) {
                throw new IllegalArgumentException(
                        "The input " + name + " is a " + bound.inputs[input].type().id() + ", not a " + type.id());
            }
            return input;
        }

        @Override
        public boolean fired(String name) {
            int p = input(name, PortType.EVENT);
            if (p < 0) {
                throw new IllegalArgumentException("This node has no event input called " + name);
            }
            return LogicEvaluator.this.fired(node(), p);
        }

        @Override
        public String text(String name) {
            CompiledNode.Behaving bound = behaving();
            int i = CompiledNode.Behaving.find(bound.inputNames, name);
            if (i >= 0 && bound.inputs[i].type() == PortType.TEXT) {
                int slot = node().in[i];
                return slot >= 0 && objects[slot] instanceof LiveText text ? text.string() : "";
            }
            int s = setting(name);
            return s < 0 ? "" : bound.texts[s];
        }

        @Override
        public LogicList list(String name) {
            int i = input(name, PortType.LIST);
            if (i < 0) {
                throw new IllegalArgumentException("This node has no list input called " + name);
            }
            int slot = node().in[i];
            if (slot >= 0 && objects[slot] instanceof LiveList list) {
                // A lower limit (the server's config) holds at once, also for a list written before it changed.
                list.trim(listLimit());
                return list;
            }
            return NO_LIST;
        }

        @Override
        public void setText(String name, CharSequence text) {
            putText(node().out + output(name, PortType.TEXT), text);
        }

        @Override
        public void setText(int output, CharSequence text) {
            putText(node().out + outputAt(output, PortType.TEXT), text);
        }

        private void putText(int slot, CharSequence text) {
            if (objects[slot] instanceof LiveText live && live.set(text)) {
                values[slot]++;
                changed = true;
            }
        }

        @Override
        public LogicList.Writer writeList(String name) {
            return startList(node().out + output(name, PortType.LIST));
        }

        @Override
        public LogicList.Writer writeList(int output) {
            return startList(node().out + outputAt(output, PortType.LIST));
        }

        private LogicList.Writer startList(int slot) {
            if (!(objects[slot] instanceof LiveList list)) {
                throw new IllegalStateException("Slot " + slot + " holds no list");
            }
            for (int i = 0; i < writingCount; i++) {
                if (writing[i] == slot) {
                    // Started again in the same call: afresh, still compared with the list before the call.
                    list.restart(listLimit());
                    return list;
                }
            }
            list.begin(listLimit());
            writing[writingCount++] = slot;
            return list;
        }

        @Override
        public int listLimit() {
            LogicContext<K> context = host;
            return context == null ? LogicList.MAX_SIZE : Math.clamp(context.maxListItems(), 1, LogicList.MAX_SIZE);
        }

        @Override
        @SuppressWarnings("unchecked") // keys hold only the Optional<NodeKey> the compiler made
        public Optional<NodeKey> key(String name) {
            CompiledNode<K> bound = node();
            if ((bound.eachItem || bound.itemFrom >= 0) && name.equals(behaving().itemInput)) {
                // The item of a For each's pass, a call or a failed job: only known now.
                K item = itemOf(bound);
                return item instanceof NodeKey key ? Optional.of(key) : Optional.empty();
            }
            int s = setting(name);
            return s < 0 ? Optional.empty() : (Optional<NodeKey>) behaving().keys[s];
        }

        @Override
        public String label(String name) {
            CompiledNode.Behaving bound = behaving();
            for (int i = 0; i < bound.inputs.length; i++) {
                if (bound.inputs[i].name().equals(name) && bound.inputs[i].type() == PortType.LABEL) {
                    return bound.inputLabels[i];
                }
            }
            int s = setting(name);
            return s < 0 ? "" : bound.texts[s];
        }

        @Override
        public boolean isSet(String name) {
            return behaving().set[settingOf(name, "setting")];
        }

        @Override
        public boolean isUsed(String name) {
            CompiledNode.Behaving bound = behaving();
            int i = CompiledNode.Behaving.find(bound.outputNames, name);
            if (i < 0) {
                throw new IllegalArgumentException("This node has no output called " + name);
            }
            return bound.used[i];
        }

        @Override
        public long watched(int watch) {
            int w = watchSlot(watch);
            CompiledNode.Behaving bound = behaving();
            if (w >= 0) {
                return bound.signals[watch] ? 0 : watchValue[w];
            }
            // The item comes while the rule runs (a For each's pass, a call, a failed job): read it now.
            CompiledNode<K> self = node();
            @Nullable
            K item = itemOf(self);
            LogicContext<K> context = host;
            if (item == null || context == null) {
                return 0;
            }
            cost += READ_COST;
            reading = self.id;
            try {
                return context.readEach(bound.kinds[watch], item, bound.watchLabels[watch], bound.watchNumbers[watch]);
            } finally {
                reading = -1;
            }
        }

        @Override
        public boolean signalled(int watch) {
            int w = watchSlot(watch);
            return w >= 0 && watchSignal[w];
        }

        @Override
        public long signalAmount(int watch) {
            int w = watchSlot(watch);
            return w >= 0 && watchSignal[w] ? watchValue[w] : 0;
        }

        @Override
        public String signalText(int watch) {
            int w = watchSlot(watch);
            return w >= 0 && watchSignal[w] ? watchText[w] : "";
        }

        @Override
        @SuppressWarnings("unchecked") // watchItem only holds the signals' items, which are K
        public boolean passSignalItem(int watch, String output) {
            output(output, PortType.ITEM);
            int w = watchSlot(watch);
            @Nullable
            K item = w >= 0 && watchSignal[w] ? (K) watchItem[w] : null;
            nodeItem[position] = item;
            nodeItemRun[position] = run;
            if (item == null) {
                return false;
            }
            if (runItemRun != run) {
                runItem = item;
                runItemRun = run;
            }
            return true;
        }

        @Override
        public void explain(String reasonKey, long a, long b, String text) {
            trace.add(node().id, reasonKey, a, b, text);
        }

        @Override
        public void setNumber(String name, long value) {
            changed |= set(node().out + output(name, PortType.NUMBER),
                    Math.clamp(value, -SettingSpec.MAX_NUMBER, SettingSpec.MAX_NUMBER));
        }

        @Override
        public void setYes(String name, boolean value) {
            changed |= set(node().out + output(name, PortType.YES_NO), value ? 1 : 0);
        }

        @Override
        public void fire(String name) {
            LogicEvaluator.this.fire(node().out + output(name, PortType.EVENT));
            changed = true;
        }

        @Override
        public void setNumber(int output, long value) {
            changed |= set(node().out + outputAt(output, PortType.NUMBER),
                    Math.clamp(value, -SettingSpec.MAX_NUMBER, SettingSpec.MAX_NUMBER));
        }

        @Override
        public void setYes(int output, boolean value) {
            changed |= set(node().out + outputAt(output, PortType.YES_NO), value ? 1 : 0);
        }

        @Override
        public void fire(int output) {
            LogicEvaluator.this.fire(node().out + outputAt(output, PortType.EVENT));
            changed = true;
        }

        @Override
        public boolean isUsed(int output) {
            CompiledNode.Behaving bound = behaving();
            if (output < 0 || output >= bound.outputs.length) {
                throw outside("Output", output, bound.outputs.length);
            }
            return output < Long.SIZE ? (bound.usedMask >>> output & 1L) != 0 : bound.used[output];
        }

        /** {@code output} when the bound node has such an output of {@code type}; else throws. */
        private int outputAt(int output, PortType type) {
            Port[] ports = behaving().outputs;
            if (output < 0 || output >= ports.length) {
                throw outside("Output", output, ports.length);
            }
            if (ports[output].type() != type) {
                throw new IllegalArgumentException("The output " + ports[output].name() + " is a "
                        + ports[output].type().id() + ", not a " + type.id());
            }
            return output;
        }

        @Override
        public long memory(int slot) {
            return memory[node().mem + memorySlot(slot)];
        }

        @Override
        public void setMemory(int slot, long value) {
            memory[node().mem + memorySlot(slot)] = value;
        }

        private int memorySlot(int slot) {
            int size = behaving().memory;
            if (slot < 0 || slot >= size) {
                throw outside("Memory slot", slot, size);
            }
            return slot;
        }

        /**
         * Keeps {@code action} for the end of the run: in the per-item batch during a For each's or a call's pass, else
         * in the run's batch, where an equal one-shot action asked again is dropped with a why line and a setting asked
         * again takes the earlier one's place. Each kept action costs the type's action points once.
         */
        @Override
        @SuppressWarnings("ReferenceEquality") // the kept action is found by identity on purpose
        public boolean act(NodeAction action) {
            int actionPoints = behaving().api.actionPoints();
            if (actionPoints == 0) {
                throw new IllegalArgumentException("Node " + behaving().api.id() + " has no action points to act with");
            }
            if (host == null) {
                return false;
            }
            ActionBatch kept = iterating ? eachBatch : batch;
            int before = kept.size();
            boolean added = kept.add(action);
            if (kept.size() > before) {
                if (iterating) {
                    eachBatchNode = grown(eachBatchNode, before);
                    eachBatchNode[before] = position;
                    eachOrder = grown(eachOrder, eachOrderCount);
                    eachOrder[eachOrderCount++] = -1 - before;
                } else {
                    batchNode = grown(batchNode, before);
                    batchNode[before] = position;
                    order = grown(order, orderCount);
                    order[orderCount++] = -1 - before;
                }
                points += actionPoints;
                return true;
            }
            if (added) {
                // A setting asked again: the later node is the one the why lines name.
                int[] nodesOf = iterating ? eachBatchNode : batchNode;
                for (int i = 0; i < kept.size(); i++) {
                    if (kept.get(i) == action) {
                        nodesOf[i] = position;
                        break;
                    }
                }
            } else if (!iterating) {
                trace.add(node().id, LogicLang.WHY_ALREADY_DONE, 0, 0);
            }
            return true;
        }

        @Override
        public @Nullable Object item(String name) {
            CompiledNode<K> bound = node();
            if ((bound.eachItem || bound.itemFrom >= 0) && name.equals(behaving().itemInput)) {
                return itemOf(bound);
            }
            int s = setting(name);
            return s < 0 ? null : behaving().items[s];
        }

        @Override
        public void charge(int checks) {
            cost += Math.max(0, checks);
        }

        @Override
        public long run() {
            return run;
        }

        @Override
        public @Nullable Object kept() {
            return hostKept[position];
        }

        @Override
        public void keep(Object value) {
            hostKept[position] = value;
        }
    }

    /** {@code array}, grown when {@code index} is past its end. */
    private static int[] grown(int[] array, int index) {
        return index < array.length ? array : Arrays.copyOf(array, Math.max(8, array.length * 2));
    }

    /** Drops the behaviour nodes' actions of the run: it failed, or a new one starts. */
    private void clearBehaviourActions() {
        // Most runs ask for nothing: skip the lists then.
        if (batch.size() > 0) {
            batch.clear();
        }
        if (eachBatch.size() > 0) {
            eachBatch.clear();
        }
        orderCount = 0;
        eachOrderCount = 0;
    }

    /**
     * What a behaviour node's action is performed with: the context's services, and the acting node
     * ({@link ActingNode}). One per evaluator, bound to the node whose action runs now.
     */
    private final class Acting implements LogicServices, ActingNode {
        @Nullable
        LogicContext<K> host;
        /** The position of the acting node; -1 outside an action. */
        int position = -1;
        private final Optional<ActingNode> self = Optional.of(this);
        /** The last service looked up, kept per host: actions ask for the same one each time. */
        private @Nullable Class<?> lastType;
        private @Nullable LogicContext<K> lastHost;
        private Optional<?> lastFound = Optional.empty();

        @Override
        // Unchecked: self is an ActingNode and lastFound was looked up for lastType, the type asked. The host is kept
        // by identity on purpose: the evaluator's one context.
        @SuppressWarnings({"unchecked", "ReferenceEquality"})
        public <T> Optional<T> service(Class<T> type) {
            if (type == ActingNode.class) {
                return (Optional<T>) self;
            }
            LogicContext<K> context = host;
            if (context == null) {
                return Optional.empty();
            }
            if (type != lastType || context != lastHost) {
                lastFound = context.service(type);
                lastType = type;
                lastHost = context;
            }
            return (Optional<T>) lastFound;
        }

        @Override
        public String nameKey() {
            return position < 0 ? "" : nodes[position].type.nameKey();
        }

        @Override
        public long memory(int slot) {
            return position < 0 ? 0 : memoryAt(position, slot);
        }

        @Override
        public void setMemory(int slot, long value) {
            if (position >= 0 && slot >= 0 && slot < nodes[position].type.memory()) {
                memory[nodes[position].mem + slot] = value;
            }
        }

        @Override
        public @Nullable Object runItem() {
            return runItemRun == run ? runItem : null;
        }
    }

    /** The script context, bound to one script node while it runs. */
    private final class Script extends ScriptNodeContext {
        @org.jspecify.annotations.Nullable
        CompiledNode<K> node;
        long time;
        boolean changed;

        private CompiledNode<K> bound() {
            CompiledNode<K> current = node;
            if (current == null) {
                throw new IllegalStateException("A script node's context was used outside its run");
            }
            return current;
        }

        @Override
        NodeType type() {
            return bound().type;
        }

        @Override
        long inputValue(int port) {
            return values[bound().in[port]];
        }

        @Override
        boolean inputFired(int port) {
            return LogicEvaluator.this.fired(bound(), port);
        }

        @Override
        void setOutput(int port, long value) {
            changed |= LogicEvaluator.this.set(bound().out + port, value);
        }

        @Override
        void fireOutput(int port) {
            LogicEvaluator.this.fire(bound().out + port);
            changed = true;
        }

        @Override
        long memoryAt(int slot) {
            return memory[bound().mem + slot];
        }

        @Override
        void memorySet(int slot, long value) {
            memory[bound().mem + slot] = value;
        }

        @Override
        public long gameTime() {
            return time;
        }
    }

    private boolean set(int slot, long value) {
        if (values[slot] == value) {
            return false;
        }
        values[slot] = value;
        return true;
    }

    private void fire(int slot) {
        values[slot] = run;
        fireCount[slot]++;
    }

    /**
     * Whether the event into input {@code port} fired this run, or, for a wire that closes a loop, in an earlier run
     * the node has not taken yet. Counting rather than comparing run ids means an event is never lost when the source
     * fires again before the node reads it; each call takes at most one event, and nodes call it once per input.
     */
    private boolean fired(CompiledNode<K> node, int port) {
        int slot = node.in[port];
        if (!node.late[port]) {
            return values[slot] == run;
        }
        // A slot fires at most once per run; leave this run's event for the next run.
        long before = fireCount[slot] - (values[slot] == run ? 1 : 0);
        int seen = inputBase[current] + port;
        if (before > lateSeen[seen]) {
            lateSeen[seen]++;
            if (lateSeen[seen] < before) {
                // More are waiting: run again next tick to take them one at a time.
                rerun = true;
                nextDirty[current] = true;
            }
            return true;
        }
        return false;
    }

    private void emit(CompiledNode<K> node, long value) {
        if (iterating) {
            emitEach(node, value);
            return;
        }
        int slot = node.action;
        if (actionRun[slot] == run) {
            if (node.op.replaces()) {
                actionValue[slot] = value;
                actionEmitter[slot] = current;
            } else {
                trace.add(node.id, LogicLang.WHY_ALREADY_DONE, 0, 0);
            }
            return;
        }
        actionRun[slot] = run;
        actionValue[slot] = value;
        actionEmitter[slot] = current;
        order = grown(order, orderCount);
        order[orderCount++] = touchedCount;
        touched[touchedCount++] = slot;
        points += node.type.actionPoints();
    }

    /**
     * An action of a For each's pass: kept per item, so each item's craft or move is its own action. A second one of
     * the same action for the same item in the run is dropped (one-shot work), as outside a For each.
     */
    private void emitEach(CompiledNode<K> node, long value) {
        @Nullable
        K found = itemOf(node);
        Object item = found == null ? NO_ITEM : found;
        if (eachCount == eachNode.length) {
            int size = Math.max(16, eachCount * 2);
            eachNode = Arrays.copyOf(eachNode, size);
            eachItem = Arrays.copyOf(eachItem, size);
            eachValue = Arrays.copyOf(eachValue, size);
            // The lookup table holds at most half its slots, so probes stay short.
            queueSlot = new int[size * 2];
            queueMark = new long[size * 2];
            for (int q = 0; q < eachCount; q++) {
                int slot = queueSlotOf(nodes[eachNode[q]].action, eachItem[q]);
                queueSlot[slot] = q;
                queueMark[slot] = run;
            }
        }
        int slot = queueSlotOf(node.action, item);
        if (queueMark[slot] == run) {
            // The same action for the same item already ran this time.
            return;
        }
        queueSlot[slot] = eachCount;
        queueMark[slot] = run;
        eachNode[eachCount] = current;
        eachItem[eachCount] = item;
        eachValue[eachCount] = value;
        eachOrder = grown(eachOrder, eachOrderCount);
        eachOrder[eachOrderCount++] = eachCount;
        eachCount++;
        points += node.type.actionPoints();
    }

    /**
     * The slot of the queue's lookup table that holds the entry for action slot {@code action} and {@code item}, or the
     * free slot where it goes. Slots marked with an older run are free, so the table needs no clearing.
     */
    private int queueSlotOf(int action, Object item) {
        int mask = queueSlot.length - 1;
        int slot = spread(action * 31 + item.hashCode()) & mask;
        while (queueMark[slot] == run) {
            int q = queueSlot[slot];
            if (nodes[eachNode[q]].action == action && item.equals(eachItem[q])) {
                return slot;
            }
            slot = (slot + 1) & mask;
        }
        return slot;
    }

    /** Mixes a hash's bits, so keys with close hashes spread over a power-of-two table. */
    private static int spread(int hash) {
        int h = hash * 0x9E3779B9;
        return h ^ (h >>> 16);
    }

    /**
     * Sends the run's actions to the context in the order the run asked for them: outside passes first, then the
     * passes' per-item ones, the core's through its methods and behaviour nodes' through {@link LogicContext#perform}.
     */
    @SuppressWarnings("unchecked") // The queue's items are only ever the passes' items, which are K.
    private void flush(LogicContext<K> context) {
        behaviourActions = batch.size() + eachBatch.size();
        if (orderCount == 0 && eachOrderCount == 0) {
            // Nothing asked: every kept action has its place in an order, so both batches are empty too.
            return;
        }
        try {
            for (int o = 0; o < orderCount; o++) {
                int entry = order[o];
                if (entry < 0) {
                    perform(context, batch.get(-1 - entry), batchNode[-1 - entry]);
                } else {
                    int slot = touched[entry];
                    CompiledNode<K> node = nodes[actionEmitter[slot]];
                    send(context, node, itemOf(node), actionValue[slot]);
                }
            }
            for (int o = 0; o < eachOrderCount; o++) {
                int entry = eachOrder[o];
                if (entry < 0) {
                    perform(context, eachBatch.get(-1 - entry), eachBatchNode[-1 - entry]);
                } else {
                    Object item = eachItem[entry];
                    send(context, nodes[eachNode[entry]], NO_ITEM.equals(item) ? null : (K) item, eachValue[entry]);
                    eachItem[entry] = NO_ITEM;
                }
            }
        } finally {
            acting = -1;
            actingServices.position = -1;
            clearBehaviourActions();
        }
    }

    /**
     * Hands a behaviour node's action to the context, with the node at {@code position} acting (its why lines and
     * memory). An action that throws gets a why line and the rest still run.
     */
    private void perform(LogicContext<K> context, NodeAction action, int position) {
        acting = nodes[position].id;
        actingServices.position = position;
        try {
            context.perform(action, actingServices);
        } catch (RuntimeException e) {
            String message = e.getMessage();
            trace.add(acting, LogicLang.WHY_ACTION_FAILED, 0, 0,
                    message == null || message.isBlank() ? e.getClass().getSimpleName() : message);
        }
    }

    /** Sends one action of {@code node} on {@code item} with {@code value} to the context. */
    private void send(LogicContext<K> context, CompiledNode<K> node, @Nullable K item, long value) {
        acting = node.id;
        switch (node.op) {
            case REDSTONE_OUT -> {
                if (node.colour >= 0) {
                    context.channel(node.colour, (int) value);
                } else {
                    context.redstone(node.label, (int) value);
                }
            }
            case PULSE_REDSTONE -> {
                if (node.colour >= 0) {
                    if (value == 0) {
                        context.pulseChannel(node.colour, (int) memory[node.mem + 1], false);
                    } else {
                        context.pulseChannel(node.colour, (int) value - 1, true);
                    }
                } else if (value == 0) {
                    context.pulse(node.label, (int) memory[node.mem + 1], false);
                } else {
                    context.pulse(node.label, (int) value - 1, true);
                }
            }
            case SET_VARIABLE -> context.setVariable(node.text, value, node.mode == 1);
            case RUN_RULE -> context.runRule(node.text, item, node.label, value, node.to);
            default -> throw new IllegalStateException("Not an action: " + node.op);
        }
    }

    /**
     * Adds a line to the why trace for the action the context is carrying out now (an action that could not run, or ran
     * only in part). Only from inside the {@link LogicContext} action calls; ignored elsewhere.
     */
    public void why(String reasonKey, long a, long b) {
        if (acting >= 0) {
            trace.add(acting, reasonKey, a, b);
        }
    }

    /**
     * {@link #why} with {@code text} filling the reason's first {@code %s} (a network's name, M7L2 row 13). Only from
     * inside the action calls; ignored elsewhere.
     */
    public void why(String reasonKey, String text) {
        if (acting >= 0) {
            trace.add(acting, reasonKey, 0, 0, text);
        }
    }

    /**
     * Adds a why line, once per run, to the node reading through {@link LogicContext#readEach} now (a For each's or a
     * call's count of another network that is not usable, M7L2 row 13); {@code text} fills the first {@code %s}.
     * Ignored outside such a read.
     */
    public void whyRead(String reasonKey, String text) {
        if (reading >= 0 && !trace.muted()) {
            if (trace.find(reading) < 0) {
                trace.add(reading, reasonKey, 0, 0, text);
            }
        } else if (reading >= 0 && readWhyNode < 0) {
            // Branch passes mute the trace; the line is added once they are over (flushReadWhy).
            readWhyNode = reading;
            readWhyKey = reasonKey;
            readWhyText = text;
        }
    }

    /** Adds the line {@link #whyRead} kept, if any, unless the node has one already. */
    private void flushReadWhy() {
        if (readWhyNode >= 0) {
            if (trace.find(readWhyNode) < 0) {
                trace.add(readWhyNode, readWhyKey, 0, 0, readWhyText);
            }
            readWhyNode = -1;
        }
    }

    /** The id of the action node the context is carrying out now; -1 outside the action calls. */
    public int actingNode() {
        return acting;
    }

    /**
     * Memory slot {@code slot} of the node at evaluation {@code position} ({@link CompiledGraph#position}); 0 for a
     * slot outside its memory. For a host that reads its own behaviour nodes' state (a crossing past its limit) between
     * runs; allocates nothing.
     */
    public long memoryAt(int position, int slot) {
        CompiledNode<K> node = nodes[position];
        return slot >= 0 && slot < node.type.memory() ? memory[node.mem + slot] : 0;
    }

    /** Checks the last run cost. */
    public int lastCost() {
        return cost;
    }

    /**
     * Action points the last run's actions cost: each action it sent (a For each's per-item actions included, a repeat
     * that replaced or was dropped not) at its type's {@link NodeType#actionPoints}. Simulated actions count too.
     */
    public int lastActionPoints() {
        return points;
    }

    /** Actions the last run sent to the context, a For each's per-item actions and behaviour nodes' included. */
    public int lastActions() {
        return touchedCount + eachCount + behaviourActions;
    }

    /** Whether a loop through a Remember or Delay node moved and wants the next run (next tick, not this one). */
    public boolean wantsRerun() {
        return rerun;
    }

    /** The game time the earliest waiting delay is due, or {@link #NO_WAKE}; the controller schedules one wake. */
    public long nextWake() {
        return nextWake;
    }

    /** Why the last run stopped where it did. */
    public RunTrace trace() {
        return trace;
    }

    /** The value in {@code slot} ({@link CompiledGraph#slot}); for events, the id of the run it last fired in. */
    public long value(int slot) {
        return values[slot];
    }

    /** The list list slot {@code slot} holds (empty for any other slot); valid until the next run. */
    public LogicList list(int slot) {
        return objects[slot] instanceof LiveList list ? list : NO_LIST;
    }

    /** The text text slot {@code slot} holds; empty for any other slot. */
    public String text(int slot) {
        return objects[slot] instanceof LiveText text ? text.string() : "";
    }

    /**
     * The game tick the delay or timer node at evaluation {@code position} ({@link CompiledGraph#position}) fires at,
     * or a pulse switches off at; 0 while it is not counting down, and for other nodes. For the editor's live view;
     * allocates nothing.
     */
    public long due(int position) {
        CompiledNode<K> node = nodes[position];
        return node.op == Op.DELAY || node.op == Op.TIMER || node.op == Op.PULSE_REDSTONE ? memory[node.mem] : 0;
    }

    /**
     * The labels of the pulse nodes whose pulse is on now (an end tick in memory). The controller ends those pulses
     * itself when the graph stops acting for real (simulate mode). Allocates; not for runs.
     */
    public List<String> pulsing() {
        List<String> out = new ArrayList<>();
        for (CompiledNode<K> node : nodes) {
            if (node.op == Op.PULSE_REDSTONE && memory[node.mem] != 0 && node.colour < 0) {
                out.add(node.label);
            }
        }
        return out;
    }

    /**
     * The network redstone channels (M7L2) pulse nodes hold on now, as bits (bit n for channel n). Like
     * {@link #pulsing()}, for ending them when the graph stops acting for real.
     */
    public int pulsingChannels() {
        int bits = 0;
        for (CompiledNode<K> node : nodes) {
            if (node.op == Op.PULSE_REDSTONE && memory[node.mem] != 0 && node.colour >= 0) {
                bits |= 1 << node.colour;
            }
        }
        return bits;
    }

    /** Runs so far. */
    public long runs() {
        return run;
    }

    /**
     * What to save of the graph's memory. Allocates; call when saving. Actions' last states are not saved: after a load
     * they set their devices and redstone once more, in case the world changed meanwhile. A pulse's end is saved, so a
     * pulse running at a save still switches off.
     */
    public LogicMemory memory() {
        List<LogicMemory.Entry> entries = new ArrayList<>();
        for (CompiledNode<K> node : nodes) {
            int size = node.type.memory();
            if (size > 0 && node.type.savesMemory()) {
                List<Long> saved = new ArrayList<>(size);
                for (int i = 0; i < size; i++) {
                    saved.add(memory[node.mem + i]);
                }
                entries.add(new LogicMemory.Entry(node.id, node.type.id(), saved));
            }
        }
        return new LogicMemory(entries);
    }

    /**
     * Restores saved memory; entries whose node is gone or changed type are dropped. Call before the first run; every
     * node runs again on the next run.
     */
    public void load(LogicMemory saved) {
        for (LogicMemory.Entry entry : saved.nodes()) {
            for (CompiledNode<K> node : nodes) {
                if (node.id == entry.node() && node.type.id().equals(entry.type()) && node.type.savesMemory()
                        && node.type.memory() == entry.values().size()) {
                    for (int i = 0; i < entry.values().size(); i++) {
                        memory[node.mem + i] = entry.values().get(i);
                    }
                }
            }
        }
        nextWake = earliestDue();
        everythingChanged();
    }

    /** The earliest due tick of a timed node, or {@link #NO_WAKE}. */
    private long earliestDue() {
        long earliest = NO_WAKE;
        for (int pos : graph.timed) {
            long due = dueAt(nodes[pos]);
            if (due != 0 && due < earliest) {
                earliest = due;
            }
        }
        return earliest;
    }

    /** The game tick a timed node (delay, timer, statistics, pulse, wait-until) wants to run at; 0 for none. */
    private long dueAt(CompiledNode<K> node) {
        if (node.op == Op.WAIT_UNTIL) {
            // The earliest timeout of the held events.
            int held = (int) Math.clamp(memory[node.mem], 0, NodeTypes.MAX_HELD);
            long earliest = 0;
            for (int i = 0; i < held; i++) {
                long timeout = memory[node.mem + 1 + i];
                if (timeout != 0 && (earliest == 0 || timeout < earliest)) {
                    earliest = timeout;
                }
            }
            return earliest;
        }
        if (node.op == Op.SEQUENCE) {
            return memory[node.mem + Sequences.MEM_DUE];
        }
        return node.op == Op.STATS ? memory[node.mem + STATS_DUE] : memory[node.mem];
    }

    /**
     * The step the step sequence at evaluation {@code position} is at (1 based), or 0 before its first run and for
     * other nodes. For tests and the live views; allocates nothing.
     */
    public long step(int position) {
        CompiledNode<K> node = nodes[position];
        return node.op == Op.SEQUENCE ? memory[node.mem + Sequences.MEM_STEP] : 0;
    }
}
