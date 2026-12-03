package dev.silencebound.maxtech.lib.logic;

import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicWatchKind;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One node of a {@link CompiledGraph}, flattened for the evaluator: slot indices instead of wires, settings resolved
 * and clamped. Written once by the compiler, then only read; nodes sit in evaluation order and refer to each other by
 * that position.
 */
final class CompiledNode<K> {
    /** The node's id in the source graph. */
    final int id;
    final NodeType type;
    final Op op;
    /** Per input port (the type's order), the value slot it reads; -1 for item and label inputs. */
    final int[] in;
    /** Per input port, whether its wire closes a loop and so is read one run later. */
    final boolean[] late;
    /** The first output's value slot; outputs follow in order. */
    final int out;
    /** The first memory slot. */
    final int mem;
    /** The watch the node reads, or -1. */
    final int watch;
    /** For a node of a behaviour type ({@link Op#BEHAVIOUR}), what its behaviour reads; null for the core's nodes. */
    final @Nullable Behaving behaving;
    /** The action slot the node emits into, or -1. */
    final int action;
    /** Positions of the nodes this one feeds within a run. */
    final int[] down;
    /** Positions of loop-breaking nodes this one feeds through a loop; they see the change next run. */
    final int[] lateDown;
    /** The mode or kind choice's index. */
    final int mode;
    final long threshold;
    /** For crossing checks, where a met condition switches back: never past the threshold on the wrong side. */
    final long switchBack;
    /** The upper bound of a between check, or the most events a wait-until node holds. */
    final long upper;
    /**
     * The counter step, delay or pulse ticks, constant value, timer or cooldown ticks, statistics window (samples or
     * ticks), filter slot, player radius, or wait-until timeout in ticks.
     */
    final long number;
    final @Nullable K item;
    /** The label (or move source); empty is the network. */
    final String label;
    /** A move's destination label; empty is the network. */
    final String to;
    /** A notice's or a display's text, a shared variable's name, or the rule a run-rule node names. */
    final String text;
    /** A notice's channel bits. */
    final int channels;
    /** Yes/no settings as bits: for between, {@link #INCLUDE_LOW} and {@link #INCLUDE_HIGH}. */
    final int flags;
    /** The network redstone channel (0 to 15) a redstone node uses instead of its label (M7L2), or -1. */
    final int colour;
    /** Per step of a step sequence, its time limit in ticks (0: none); empty for other nodes. */
    final long[] table;

    /**
     * The position of the For each whose branch the node is in (M7L2 row 18), or of the "Run by another rule" node
     * whose call branch it is in (M7L2 row 19); -1 for neither.
     */
    final int branch;
    /**
     * Whether the node's item input is wired from a For each's "item", or from a parameter in a call branch: it takes
     * the item of the pass.
     */
    final boolean eachItem;
    /**
     * The position of the crafting-job-failed node whose "missing item" output feeds the node's item input (M7L2): it
     * takes that run's missing item. -1 for none.
     */
    final int itemFrom;
    /** With {@link #eachItem}: the parameter whose call item it takes (its place among the rule's), or -1. */
    final int param;
    /**
     * For a For each or a call branch's "Run by another rule": the positions of its branch's nodes, in evaluation
     * order; empty for other nodes.
     */
    final int[] body;
    /**
     * For a For each: the positions of the nodes that read its "each" or "item" output directly; for a call, its own.
     */
    final int[] entry;
    /** For a For each or a call: the event output slots of its branch's nodes, cleared before each pass. */
    final int[] bodyEvents;
    /** For a For each with the list source: the items set in it, in order; empty otherwise. */
    final List<K> items;

    static final int INCLUDE_LOW = 1;
    static final int INCLUDE_HIGH = 2;

    CompiledNode(int id, NodeType type, int[] in, boolean[] late, int out, int mem, int watch,
            @Nullable Behaving behaving, int action, int[] down, int[] lateDown, int mode, long threshold,
            long switchBack, long upper, long number, @Nullable K item, String label, String to, String text,
            int channels, int flags, int colour, long[] table, int branch, boolean eachItem, int param, int itemFrom,
            int[] body, int[] entry, int[] bodyEvents, List<K> items) {
        this.table = table;
        this.itemFrom = itemFrom;
        this.branch = branch;
        this.eachItem = eachItem;
        this.param = param;
        this.body = body;
        this.entry = entry;
        this.bodyEvents = bodyEvents;
        this.items = items;
        this.colour = colour;
        this.id = id;
        this.type = type;
        this.op = type.op();
        this.in = in;
        this.late = late;
        this.out = out;
        this.mem = mem;
        this.watch = watch;
        this.behaving = behaving;
        this.action = action;
        this.down = down;
        this.lateDown = lateDown;
        this.mode = mode;
        this.threshold = threshold;
        this.switchBack = switchBack;
        this.upper = upper;
        this.number = number;
        this.item = item;
        this.label = label;
        this.to = to;
        this.text = text;
        this.channels = channels;
        this.flags = flags;
    }

    /**
     * What a behaviour node reads, resolved when the rule is compiled: its ports as the node shows them, its settings'
     * values, and per declared watch the graph's watch (or -1 when the node takes its item while the rule runs, so the
     * evaluator reads it then with the kind, label and number here).
     */
    static final class Behaving {
        final LogicNodeType api;
        final NodeBehaviour behaviour;
        /** What the behaviour prepared from the node's settings ({@link NodeBehaviour#prepare}). */
        final Object prepared;
        /** The node's input and output ports in its own order, which its value slots follow. */
        final Port[] inputs;
        final Port[] outputs;
        /** The ports' names, for lookups by name ({@link #find}). */
        final String[] inputNames;
        final String[] outputNames;
        /** Per output, whether a wire leaves it. */
        final boolean[] used;
        /** {@link #used} of the first 64 outputs as bits, output 0 lowest; later outputs read {@link #used}. */
        final long usedMask;
        /** Memory slots the node keeps ({@link LogicNodeType#memory()}). */
        final int memory;
        /**
         * Per setting (the type's order): its name, number (choice index, 1 or 0 for a flag), text, item and whether
         * set.
         */
        final String[] settingNames;
        final SettingKind[] settingKinds;
        final long[] numbers;
        final String[] texts;
        /**
         * Per setting, the {@code Optional<NodeKey>} {@link dev.silencebound.maxtech.lib.api.logic.NodeContext#key}
         * hands out.
         */
        final Object[] keys;
        /** Per setting holding a key, the item the graph names (its {@code K}); null for none and other settings. */
        final @Nullable Object[] items;
        final boolean[] set;
        /** Per setting, whether an input has its name, so the input is read in its place. */
        final boolean[] shadowed;
        /** Per input, the label it carries (wired or its same-named setting); empty for other inputs. */
        final String[] inputLabels;
        /** Per declared watch: the graph's watch index or -1, and for -1 what to read while the rule runs. */
        final int[] watches;
        final LogicWatchKind[] kinds;
        /** Per declared watch, whether its kind is a signal. */
        final boolean[] signals;
        final String[] watchLabels;
        final long[] watchNumbers;
        /** The input the node's item, fluid or tag setting is named after, which takes an item while the rule runs. */
        final String itemInput;
        /**
         * Whether the behaviour is a {@link CrossingBehaviour} on a graph watch, which the evaluator runs and asks
         * itself, without calls through the node's context; then the crossing's mode, limit and switch-back value and
         * whether a wire leaves its value output.
         */
        final boolean crossing;
        final int crossMode;
        final long crossThreshold;
        final long crossSwitchBack;
        final boolean crossValueUsed;

        Behaving(LogicNodeType api, NodeBehaviour behaviour, Object prepared, Port[] inputs, Port[] outputs,
                boolean[] used, String[] settingNames, SettingKind[] settingKinds, long[] numbers, String[] texts,
                Object[] keys, @Nullable Object[] items, boolean[] set, String[] inputLabels, int[] watches,
                LogicWatchKind[] kinds, String[] watchLabels, long[] watchNumbers, String itemInput) {
            this.itemInput = itemInput;
            this.api = api;
            this.behaviour = behaviour;
            this.prepared = prepared;
            this.inputs = inputs;
            this.outputs = outputs;
            this.inputNames = names(inputs);
            this.outputNames = names(outputs);
            this.used = used;
            long mask = 0;
            for (int i = 0; i < used.length && i < Long.SIZE; i++) {
                mask |= used[i] ? 1L << i : 0;
            }
            this.usedMask = mask;
            this.memory = api.memory();
            this.settingNames = settingNames;
            this.settingKinds = settingKinds;
            this.numbers = numbers;
            this.texts = texts;
            this.keys = keys;
            this.items = items;
            this.set = set;
            this.shadowed = new boolean[settingNames.length];
            for (int s = 0; s < settingNames.length; s++) {
                this.shadowed[s] = find(this.inputNames, settingNames[s]) >= 0;
            }
            this.inputLabels = inputLabels;
            this.watches = watches;
            this.kinds = kinds;
            this.signals = new boolean[kinds.length];
            for (int w = 0; w < kinds.length; w++) {
                this.signals[w] = kinds[w].signal();
            }
            this.watchLabels = watchLabels;
            this.watchNumbers = watchNumbers;
            boolean fast = behaviour instanceof CrossingBehaviour && prepared instanceof CrossingBehaviour.Limits
                    && watches.length == 1 && watches[0] >= 0 && !signals[0] && memory >= 1 && outputs.length == 3
                    && outputs[CrossingBehaviour.CROSSED].type() == PortType.EVENT
                    && outputs[CrossingBehaviour.PAST].type() == PortType.YES_NO
                    && outputs[CrossingBehaviour.VALUE_OUT].type() == PortType.NUMBER;
            CrossingBehaviour.Limits limits = fast ? (CrossingBehaviour.Limits) prepared : null;
            this.crossing = limits != null;
            this.crossMode = limits == null ? 0 : limits.mode();
            this.crossThreshold = limits == null ? 0 : limits.threshold();
            this.crossSwitchBack = limits == null ? 0 : limits.switchBack();
            this.crossValueUsed = used.length > CrossingBehaviour.VALUE_OUT && used[CrossingBehaviour.VALUE_OUT];
        }

        private static String[] names(Port[] ports) {
            String[] names = new String[ports.length];
            for (int i = 0; i < ports.length; i++) {
                names[i] = ports[i].name();
            }
            return names;
        }

        /**
         * The index of {@code name} in {@code names}, or -1. Behaviours name ports and settings with the constants
         * their type was declared with, so the same instance usually matches first; equal text is the fallback.
         */
        @SuppressWarnings({"ReferenceEquality", "StringEquality"}) // identity first on purpose; equals follows
        static int find(String[] names, String name) {
            for (int i = 0; i < names.length; i++) {
                if (names[i] == name) {
                    return i;
                }
            }
            for (int i = 0; i < names.length; i++) {
                if (names[i].equals(name)) {
                    return i;
                }
            }
            return -1;
        }

        /** The declared watch of this node that is graph watch {@code watch}, or -1. */
        int local(int watch) {
            for (int i = 0; i < watches.length; i++) {
                if (watches[i] == watch) {
                    return i;
                }
            }
            return -1;
        }
    }
}
