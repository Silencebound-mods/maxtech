package dev.silencebound.maxtech.lib.logic;

import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPort;
import dev.silencebound.maxtech.lib.api.logic.LogicSetting;
import dev.silencebound.maxtech.lib.api.logic.LogicWatch;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A kind of node: its ports, settings, cost and behaviour, as the engine runs it. The core's built-in types run by
 * their {@link Op}; types registered through Lib's logic api with a behaviour ({@link Op#BEHAVIOUR}, Storage's network
 * nodes and other mods' nodes) are made from their {@link LogicNodeType} ({@link NodeTypes#byId}). Immutable and safe
 * on any thread.
 */
public final class NodeType {
    private final String id;
    private final NodeCategory category;
    private final Op op;
    private final List<Port> inputs;
    private final List<Port> outputs;
    private final List<SettingSpec> settings;
    private final int cost;
    private final int memory;
    private final boolean breaksLoops;
    private final boolean common;
    private final String nameKey;
    /** For a script node type, what runs it; null for built-in types and a missing script's stand-in. */
    private final @Nullable ScriptNodeLogic script;
    private final boolean missingScript;
    /** For a behaviour type, its api description; null for the core's types and script types. */
    private final @Nullable LogicNodeType api;
    private final NodeHints hints;

    NodeType(String id, String english, NodeCategory category, Op op, List<Port> inputs, List<Port> outputs,
            List<SettingSpec> settings, int cost, int memory, boolean breaksLoops, boolean common) {
        this(id, LogicLang.add("node." + id, english), category, op, inputs, outputs, settings, cost, memory,
                breaksLoops, common, null, false);
    }

    /**
     * A type whose name key is already declared: script node types ({@link ScriptNodes}), whose texts come from the
     * pack, and the stand-in for a script node type no script registers now ({@code missingScript}).
     */
    NodeType(String id, String nameKey, NodeCategory category, Op op, List<Port> inputs, List<Port> outputs,
            List<SettingSpec> settings, int cost, int memory, boolean breaksLoops, boolean common,
            @Nullable ScriptNodeLogic script, boolean missingScript) {
        this.id = id;
        this.category = category;
        this.op = op;
        this.inputs = List.copyOf(inputs);
        this.outputs = List.copyOf(outputs);
        this.settings = List.copyOf(settings);
        this.cost = cost;
        this.memory = memory;
        this.breaksLoops = breaksLoops;
        this.common = common;
        this.nameKey = nameKey;
        this.script = script;
        this.missingScript = missingScript;
        this.api = null;
        this.hints = NodeHints.NONE;
    }

    /** The type a behaviour type registered through Lib's logic api runs as, with its host's {@code hints}. */
    NodeType(LogicNodeType api, NodeHints hints) {
        this.id = api.id();
        this.category = NodeCategory.valueOf(api.category().name());
        this.op = Op.BEHAVIOUR;
        this.inputs = ports(api.inputs());
        this.outputs = ports(api.outputs());
        List<SettingSpec> specs = new ArrayList<>(api.settings().size());
        for (LogicSetting setting : api.settings()) {
            specs.add(new SettingSpec(setting.name(), SettingKind.valueOf(setting.kind().name()), setting.min(),
                    setting.max(), setting.defaultValue(), setting.choices(), setting.required(), setting.nameKey()));
        }
        this.settings = List.copyOf(specs);
        this.cost = api.cost();
        this.memory = api.memory();
        this.breaksLoops = api.breaksLoops();
        this.common = api.common();
        this.nameKey = api.nameKey();
        this.script = null;
        this.missingScript = false;
        this.api = api;
        this.hints = hints;
    }

    /**
     * The ports of {@code all} whose name and type are among {@code picked}, in order; {@code all} when every one is.
     */
    private static List<Port> shown(List<Port> all, List<LogicPort> picked) {
        if (picked.size() == all.size()) {
            return all;
        }
        List<Port> out = new ArrayList<>(picked.size());
        for (Port port : all) {
            for (LogicPort pick : picked) {
                if (pick.name().equals(port.name()) && pick.type().name().equals(port.type().name())) {
                    out.add(port);
                    break;
                }
            }
        }
        return List.copyOf(out);
    }

    private static List<Port> ports(List<LogicPort> ports) {
        List<Port> out = new ArrayList<>(ports.size());
        for (LogicPort port : ports) {
            out.add(new Port(port.name(), PortType.valueOf(port.type().name()), port.required(), port.fallback(),
                    port.nameKey()));
        }
        return List.copyOf(out);
    }

    /** The saved id, stable across versions. */
    public String id() {
        return id;
    }

    public NodeCategory category() {
        return category;
    }

    public Op op() {
        return op;
    }

    /**
     * Every input port the type declares, in display order. For a step sequence that is the ports of its most steps; a
     * node shows {@link #inputs(NodeSettings)}.
     */
    public List<Port> inputs() {
        return inputs;
    }

    /**
     * The input ports a node with {@code settings} has: the declared ones, except that a step sequence has those of its
     * own step count ({@link Sequences}), always the first ones, so a port's position never depends on the settings.
     */
    public List<Port> inputs(NodeSettings<?> settings) {
        LogicNodeType described = api;
        if (described != null) {
            return shown(inputs, described.inputs(NodeTypes.settingsView(this, settings)));
        }
        if (op == Op.SUBRULE) {
            return SubRules.callPorts(settings, true);
        }
        if (op == Op.SUBRULE_OUTPUT) {
            return List.of(inputs.get(SubRules.kindIndex(settings)));
        }
        if (op != Op.SEQUENCE) {
            return inputs;
        }
        return inputs.subList(0, Sequences.inputCount(Sequences.steps(settings)));
    }

    /**
     * The output ports a node with {@code settings} has. Fixed for every type but the constant and the parameter, whose
     * single output takes the type its kind setting picks, and the step sequence, which has the first ones for its step
     * count.
     */
    public List<Port> outputs(NodeSettings<?> settings) {
        LogicNodeType described = api;
        if (described != null) {
            return shown(outputs, described.outputs(NodeTypes.settingsView(this, settings)));
        }
        if (op == Op.SEQUENCE) {
            return outputs.subList(0, Sequences.outputCount(Sequences.steps(settings)));
        }
        if (op == Op.SUBRULE) {
            return SubRules.callPorts(settings, false);
        }
        if (op == Op.SUBRULE_INPUT) {
            return List.of(outputs.get(SubRules.kindIndex(settings)));
        }
        if (op != Op.CONSTANT && op != Op.PARAMETER) {
            return outputs;
        }
        int kind = setting(NodeTypes.KIND).map(spec -> spec.choiceIndex(settings.text(NodeTypes.KIND).orElse("")))
                .orElse(0);
        return List.of(outputs.get(kind));
    }

    /** The output ports as declared (for the constant, every kind's); see {@link #outputs(NodeSettings)}. */
    List<Port> declaredOutputs() {
        return outputs;
    }

    /** The settings in display order. */
    public List<SettingSpec> settings() {
        return settings;
    }

    /** The setting called {@code name}. */
    public Optional<SettingSpec> setting(String name) {
        for (SettingSpec spec : settings) {
            if (spec.name().equals(name)) {
                return Optional.of(spec);
            }
        }
        return Optional.empty();
    }

    /** Checks one evaluation of a node of this type costs against the team budget. */
    public int cost() {
        return cost;
    }

    /**
     * Action points each action a node of this type sends costs against the team's action budget, separate from its
     * {@link #cost} in checks; 0 for types that do not act.
     */
    public int actionPoints() {
        LogicNodeType described = api;
        return described != null ? described.actionPoints() : op.actionPoints();
    }

    /** Longs of memory a node of this type keeps between runs (and saves). */
    public int memory() {
        return memory;
    }

    /**
     * Whether a loop may pass through this node: its inputs inside a loop are read one run later, so a loop through it
     * steps once per run instead of spinning (Remember and Delay nodes).
     */
    public boolean breaksLoops() {
        return breaksLoops;
    }

    /**
     * Whether the editor's palette lists the type under "Common", its default view; "All" lists every type.
     */
    public boolean common() {
        return common;
    }

    /** The node's player-facing name. */
    public String nameKey() {
        return nameKey;
    }

    /** One or two plain sentences on what the node does, shown when the palette row is hovered. */
    public String descriptionKey() {
        LogicNodeType described = api;
        if (described != null) {
            return described.descriptionKey();
        }
        return LogicLang.PREFIX + "node." + id + ".desc";
    }

    /**
     * The node as a sentence, for the card view ({@link RuleCards}): a template whose {@code {name}} placeholders name
     * the type's settings and inputs, such as "every {interval} seconds". {@link NodeSentence} fills it in.
     */
    public String sentenceKey() {
        LogicNodeType described = api;
        if (described != null) {
            return described.sentenceKey();
        }
        return LogicLang.PREFIX + "node." + id + ".sentence";
    }

    /** For a behaviour type, its api description; empty for the core's own types and script types. */
    public Optional<LogicNodeType> api() {
        return Optional.ofNullable(api);
    }

    /** For a behaviour type, what runs it; null otherwise. */
    @Nullable
    NodeBehaviour behaviour() {
        LogicNodeType described = api;
        return described == null ? null : described.behaviour().orElse(null);
    }

    /** What a node of this type watches beside the core's own watches; empty for the core's types. */
    List<LogicWatch> watches() {
        LogicNodeType described = api;
        return described == null ? List.of() : described.watches();
    }

    /**
     * Whether a node of this type saves its memory with the rule: the core's actions do not (they set their devices
     * once more after a load), a behaviour type unless its host says so ({@link NodeHints#savesMemory}).
     */
    public boolean savesMemory() {
        return op == Op.BEHAVIOUR ? hints.savesMemory() : op.savesMemory();
    }

    /** What the host mod tells the engine of this behaviour type; {@link NodeHints#NONE} for others. */
    public NodeHints hints() {
        return hints;
    }

    /** For a script node type, what runs it; null otherwise. */
    @Nullable
    ScriptNodeLogic script() {
        return script;
    }

    /** Whether this is a pack's script node type ({@link ScriptNodes}), registered or missing. */
    public boolean scripted() {
        return op == Op.SCRIPT;
    }

    /**
     * Whether this stands in for a script node type no script registers now (the script was removed or failed to load):
     * the node keeps its settings and wires, but the graph does not compile until the script is back.
     */
    public boolean missingScript() {
        return missingScript;
    }

    @Override
    public String toString() {
        return id;
    }
}
