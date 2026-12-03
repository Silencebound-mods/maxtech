package dev.silencebound.maxtech.lib.api.logic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A kind of node: its id, ports, settings, palette category, lang keys, cost and memory, and for another mod's node the
 * {@link NodeBehaviour} that runs it. Made with {@link #builder}, registered once with
 * {@link LogicRegistry#register(LogicNodeType)}. Immutable and safe on any thread.
 * <p>
 * Ids: MaxTech's built-in nodes have bare ids ({@code item_count}); every other node's id is {@code namespace:path}
 * ({@code mymod:vat_done}), at most {@link #MAX_ID} characters. Saved rules name the node by id, and its ports and
 * settings by name, so none of them change once released.
 * <p>
 * Lang keys: the node's name is {@link #nameKey()}, its hover text {@code nameKey + ".desc"} and its card sentence
 * {@code nameKey + ".sentence"} (a template whose {@code {name}} placeholders name settings and inputs). By default
 * {@code nameKey} is {@code gui.<namespace>.logic.node.<path>}, where a bare id's namespace is its owner's mod id, and
 * the ports and settings the builder names get {@code gui.<namespace>.logic.port.<name>} and {@code ...setting.<name>};
 * {@link Builder#langPrefix} replaces the {@code gui.<namespace>.logic.} part.
 */
@ApiStatus.Experimental
public final class LogicNodeType {
    /** Longest node id. */
    public static final int MAX_ID = 64;
    /** Most inputs, and most outputs, a node with a behaviour has. */
    public static final int MAX_BEHAVIOUR_PORTS = 16;
    /** Most memory slots a node with a behaviour keeps. */
    public static final int MAX_BEHAVIOUR_MEMORY = 64;
    /** The most checks one run of a node with a behaviour may cost. */
    public static final int MAX_BEHAVIOUR_COST = 64;
    /** The most action points each action of a node with a behaviour may cost. */
    public static final int MAX_BEHAVIOUR_ACTION_POINTS = 64;
    /** Most watches one node type declares. */
    public static final int MAX_WATCHES = 8;

    static final Pattern BARE_ID = Pattern.compile("[a-z0-9_]+");
    static final Pattern NAMESPACED_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    static final Pattern MOD_ID = Pattern.compile("[a-z0-9_.-]+");

    private final String owner;
    private final String id;
    private final LogicCategory category;
    private final List<LogicPort> inputs;
    private final List<LogicPort> outputs;
    private final List<LogicSetting> settings;
    private final int cost;
    private final int memory;
    private final int actionPoints;
    private final PortShape shape;
    private final boolean breaksLoops;
    private final boolean common;
    private final String nameKey;
    private final Optional<NodeBehaviour> behaviour;
    private final List<LogicWatch> watches;

    private LogicNodeType(Builder builder, String nameKey) {
        this.owner = builder.owner;
        this.id = builder.id;
        this.category = builder.category;
        this.inputs = List.copyOf(builder.inputs);
        this.outputs = List.copyOf(builder.outputs);
        this.settings = List.copyOf(builder.settings);
        this.cost = builder.cost;
        this.memory = builder.memory;
        this.actionPoints = builder.actionPoints;
        this.shape = builder.shape;
        this.breaksLoops = builder.breaksLoops;
        this.common = builder.common;
        this.nameKey = nameKey;
        this.behaviour = Optional.ofNullable(builder.behaviour);
        this.watches = List.copyOf(builder.watches);
    }

    /**
     * Starts a node type.
     *
     * @param owner
     *            the mod id of the mod registering it; only {@code maxtech_storage} may register bare ids
     * @param id
     *            the saved id: bare for MaxTech's built-in nodes, else {@code namespace:path}
     */
    public static Builder builder(String owner, String id) {
        return new Builder(owner, id);
    }

    /** The mod id of the mod that registered the type. */
    public String owner() {
        return owner;
    }

    /** The saved id, stable across versions. */
    public String id() {
        return id;
    }

    /** Whether the id has no namespace: one of MaxTech's built-in nodes. */
    public boolean bare() {
        return id.indexOf(':') < 0;
    }

    /** The editor palette's group. */
    public LogicCategory category() {
        return category;
    }

    /** Every declared input in display order; a node shows {@link #inputs(NodeSettingsView)}. */
    public List<LogicPort> inputs() {
        return inputs;
    }

    /** Every declared output in display order; a node shows {@link #outputs(NodeSettingsView)}. */
    public List<LogicPort> outputs() {
        return outputs;
    }

    /** The inputs a node with {@code settings} shows, by the type's {@link PortShape}. */
    public List<LogicPort> inputs(NodeSettingsView settings) {
        return shape.inputs(this, settings);
    }

    /** The outputs a node with {@code settings} shows, by the type's {@link PortShape}. */
    public List<LogicPort> outputs(NodeSettingsView settings) {
        return shape.outputs(this, settings);
    }

    /**
     * The index of output {@code name} among the {@linkplain #outputs(NodeSettingsView) outputs a node with {@code
     * settings} shows}, for {@link NodeContext}'s index-based output methods; -1 when that node does not show it. With
     * the default shape it is the output's place among {@link #outputs()}. Meant for {@link NodeBehaviour#prepare}, not
     * for every run: it walks the ports and may build the shape's list.
     */
    public int outputIndex(NodeSettingsView settings, String name) {
        List<LogicPort> shown = outputs(settings);
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** The settings in display order. */
    public List<LogicSetting> settings() {
        return settings;
    }

    /** The setting called {@code name}, or empty. */
    public Optional<LogicSetting> setting(String name) {
        for (LogicSetting setting : settings) {
            if (setting.name().equals(name)) {
                return Optional.of(setting);
            }
        }
        return Optional.empty();
    }

    /** Checks one run of a node of this type costs against its team's budget. */
    public int cost() {
        return cost;
    }

    /** Longs of memory a node of this type keeps between runs (and saves). */
    public int memory() {
        return memory;
    }

    /** Action points each action a node of this type asks for costs; 0 for types that never act. */
    public int actionPoints() {
        return actionPoints;
    }

    /**
     * Whether a loop may pass through this node: its inputs inside a loop are read one run later, so the loop steps
     * once per run instead of spinning.
     */
    public boolean breaksLoops() {
        return breaksLoops;
    }

    /** Whether the editor's palette lists the type in its default "Common" view; "All" lists every type. */
    public boolean common() {
        return common;
    }

    /** The lang key of the node's player-facing name. */
    public String nameKey() {
        return nameKey;
    }

    /** The lang key of one or two plain sentences on what the node does, shown on hover in the palette. */
    public String descriptionKey() {
        return nameKey + ".desc";
    }

    /** The lang key of the node as a sentence for the card view, such as "every {interval} seconds". */
    public String sentenceKey() {
        return nameKey + ".sentence";
    }

    /**
     * What runs a node of this type; empty for the types the engine's host runs itself (MaxTech's built-in nodes and
     * pack script nodes). The same {@code Optional} every call.
     */
    public Optional<NodeBehaviour> behaviour() {
        return behaviour;
    }

    /**
     * What a node of this type watches, in the order declared; the node reads each by its index here
     * ({@link NodeContext#watched}). Empty for a type that reads only its inputs.
     */
    public List<LogicWatch> watches() {
        return watches;
    }

    @Override
    public String toString() {
        return id;
    }

    /** Builds a {@link LogicNodeType}; every method returns this builder. Not thread-safe. */
    public static final class Builder {
        private final String owner;
        private final String id;
        private final String langPrefixDefault;
        private final String path;
        private LogicCategory category = LogicCategory.CHECK;
        private final List<LogicPort> inputs = new ArrayList<>();
        private final List<LogicPort> outputs = new ArrayList<>();
        private final List<LogicSetting> settings = new ArrayList<>();
        private int cost = 1;
        private int memory;
        private int actionPoints;
        private PortShape shape = PortShape.ALL;
        private boolean breaksLoops;
        private boolean common;
        private @Nullable String langPrefix;
        private @Nullable String nameKey;
        private @Nullable NodeBehaviour behaviour;
        private final List<LogicWatch> watches = new ArrayList<>();

        private Builder(String owner, String id) {
            if (!MOD_ID.matcher(owner).matches()) {
                throw new IllegalArgumentException("Node owner " + owner + " is not a mod id");
            }
            if (id.length() > MAX_ID || !(BARE_ID.matcher(id).matches() || NAMESPACED_ID.matcher(id).matches())) {
                throw new IllegalArgumentException("Node id " + id
                        + " must look like my_node or mymod:my_node (lower case, at most " + MAX_ID + " characters)");
            }
            this.owner = owner;
            this.id = id;
            int colon = id.indexOf(':');
            this.path = colon < 0 ? id : id.substring(colon + 1);
            this.langPrefixDefault = "gui." + (colon < 0 ? owner : id.substring(0, colon)) + ".logic.";
        }

        /** The palette group; {@link LogicCategory#CHECK} when not set. */
        public Builder category(LogicCategory category) {
            this.category = category;
            return this;
        }

        /** Adds an input. */
        public Builder input(LogicPort port) {
            inputs.add(port);
            return this;
        }

        /** Adds an optional input that reads 0 (no) without a wire, named by the port lang key. */
        public Builder input(String name, LogicPortType type) {
            return input(new LogicPort(name, type, false, 0, prefix() + "port." + name));
        }

        /** Adds an input the rule is incomplete without, named by the port lang key. */
        public Builder requiredInput(String name, LogicPortType type) {
            return input(new LogicPort(name, type, true, 0, prefix() + "port." + name));
        }

        /** Adds an output. */
        public Builder output(LogicPort port) {
            outputs.add(port);
            return this;
        }

        /** Adds an output named by the port lang key. */
        public Builder output(String name, LogicPortType type) {
            return output(new LogicPort(name, type, false, 0, prefix() + "port." + name));
        }

        /** Adds a setting. */
        public Builder setting(LogicSetting setting) {
            settings.add(setting);
            return this;
        }

        /** Adds a number setting named by the setting lang key. */
        public Builder numberSetting(String name, long min, long max, long defaultValue) {
            return setting(LogicSetting.number(name, min, max, defaultValue, prefix() + "setting." + name));
        }

        /** Adds a yes/no setting named by the setting lang key. */
        public Builder flagSetting(String name, boolean defaultValue) {
            return setting(LogicSetting.flag(name, defaultValue, prefix() + "setting." + name));
        }

        /** Checks one run costs, 1 when not set; at most {@link #MAX_BEHAVIOUR_COST} for a node with a behaviour. */
        public Builder cost(int checks) {
            this.cost = checks;
            return this;
        }

        /** Memory slots kept between runs and saved; at most {@link #MAX_BEHAVIOUR_MEMORY} with a behaviour. */
        public Builder memory(int slots) {
            this.memory = slots;
            return this;
        }

        /**
         * Action points each action the node asks for costs, 0 (never acts) when not set; at most
         * {@link #MAX_BEHAVIOUR_ACTION_POINTS} with a behaviour.
         */
        public Builder actionPoints(int points) {
            this.actionPoints = points;
            return this;
        }

        /** Which declared ports a node shows with its settings; {@link PortShape#ALL} when not set. */
        public Builder ports(PortShape shape) {
            this.shape = shape;
            return this;
        }

        /** Whether a loop may pass through the node (see {@link LogicNodeType#breaksLoops()}); no when not set. */
        public Builder breaksLoops(boolean breaksLoops) {
            this.breaksLoops = breaksLoops;
            return this;
        }

        /** Whether the palette's "Common" view lists the node; no when not set. */
        public Builder common(boolean common) {
            this.common = common;
            return this;
        }

        /**
         * The start of the node's lang keys, such as {@code gui.mymod.logic.}; the node's name is
         * {@code <prefix>node.<path>}. Set it before naming ports and settings by name, which use it too.
         */
        public Builder langPrefix(String prefix) {
            if (prefix.isEmpty()) {
                throw new IllegalArgumentException("Node " + id + " has an empty lang prefix");
            }
            this.langPrefix = prefix;
            return this;
        }

        /**
         * The node's name key in full, replacing {@code <prefix>node.<path>}; its description and sentence keys follow
         * it. For types whose keys were fixed before this api (pack script nodes keep the whole id in theirs).
         */
        public Builder nameKey(String key) {
            if (key.isEmpty()) {
                throw new IllegalArgumentException("Node " + id + " has an empty name key");
            }
            this.nameKey = key;
            return this;
        }

        /**
         * Adds a watch (see {@link LogicWatch}): the host wakes the node when its value changes or its event happens.
         * At most {@link #MAX_WATCHES}; only a node with a behaviour declares them.
         */
        public Builder watch(LogicWatch watch) {
            watches.add(watch);
            return this;
        }

        /**
         * What runs the node. Required for every node but those the engine's host runs itself (see
         * {@link LogicRegistry#register(LogicNodeType)}).
         */
        public Builder behaviour(NodeBehaviour behaviour) {
            this.behaviour = behaviour;
            return this;
        }

        /**
         * The node type. Throws {@link IllegalArgumentException} when two inputs (or two outputs) share a name and
         * type, two settings share a name, the cost, memory or action points are negative, or, for a node with a
         * behaviour: two inputs (or outputs) share a name, or the ports, memory, cost or action points pass the
         * {@code MAX_BEHAVIOUR_*} limits (cost at least 1); or when it declares watches without a behaviour, more than
         * {@link #MAX_WATCHES}, or one whose item or label names no input or setting of the type. Whether a node may
         * lack a behaviour is the registry's check.
         */
        public LogicNodeType build() {
            if (cost < 0 || memory < 0 || actionPoints < 0) {
                throw new IllegalArgumentException("Node " + id + " has a negative cost, memory or action points");
            }
            checkPorts(inputs, "inputs");
            checkPorts(outputs, "outputs");
            if (!watches.isEmpty() && behaviour == null) {
                throw new IllegalArgumentException("Node " + id + " watches something but has no behaviour");
            }
            if (watches.size() > MAX_WATCHES) {
                throw new IllegalArgumentException("Node " + id + " has more than " + MAX_WATCHES + " watches");
            }
            for (LogicWatch watch : watches) {
                checkWatchSource(watch.item(), "item", watch);
                checkWatchSource(watch.label(), "label", watch);
            }
            Set<String> names = new HashSet<>();
            for (LogicSetting setting : settings) {
                if (!names.add(setting.name())) {
                    throw new IllegalArgumentException("Node " + id + " has two settings called " + setting.name());
                }
            }
            if (behaviour != null && (memory > MAX_BEHAVIOUR_MEMORY || cost < 1 || cost > MAX_BEHAVIOUR_COST
                    || actionPoints > MAX_BEHAVIOUR_ACTION_POINTS)) {
                throw new IllegalArgumentException("Node " + id + " needs a cost from 1 to " + MAX_BEHAVIOUR_COST
                        + ", at most " + MAX_BEHAVIOUR_MEMORY + " memory slots and at most "
                        + MAX_BEHAVIOUR_ACTION_POINTS + " action points");
            }
            return new LogicNodeType(this, nameKey != null ? nameKey : prefix() + "node." + path);
        }

        private void checkPorts(List<LogicPort> ports, String what) {
            Set<String> seen = new HashSet<>();
            for (LogicPort port : ports) {
                boolean free = behaviour != null
                        ? seen.add(port.name())
                        : seen.add(port.name() + '/' + port.type().id());
                if (!free) {
                    throw new IllegalArgumentException("Node " + id + " has two " + what + " called " + port.name());
                }
            }
            if (behaviour != null && ports.size() > MAX_BEHAVIOUR_PORTS) {
                throw new IllegalArgumentException("Node " + id + " has more than " + MAX_BEHAVIOUR_PORTS + " " + what);
            }
        }

        /** A watch's item or label names an input or a setting of the type, when it names one. */
        private void checkWatchSource(String name, String what, LogicWatch watch) {
            if (name.isEmpty()) {
                return;
            }
            for (LogicPort port : inputs) {
                if (port.name().equals(name)) {
                    return;
                }
            }
            for (LogicSetting setting : settings) {
                if (setting.name().equals(name)) {
                    return;
                }
            }
            throw new IllegalArgumentException(
                    "Node " + id + " watches " + watch + " with its " + what + " from " + name + ", which it lacks");
        }

        private String prefix() {
            return langPrefix != null ? langPrefix : langPrefixDefault;
        }
    }
}
