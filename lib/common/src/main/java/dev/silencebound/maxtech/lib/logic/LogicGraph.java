package dev.silencebound.maxtech.lib.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A logic graph as the player built it: nodes and wires, nothing checked yet. {@link LogicCompiler} turns it into a
 * {@link CompiledGraph} or a list of errors. Immutable.
 *
 * <p>
 * Saved as {@code {"version": 1, "nodes": [...], "wires": [...]}}, plus {@code "groups": [...]} only when the rule has
 * groups (frames with titles around nodes, drawn by the editor and ignored by the compiler), so a rule without groups
 * saves exactly as it did before they existed and older saves load unchanged. A graph saved by a newer format version
 * fails to decode rather than losing what it does not understand; older versions are upgraded here when the format
 * changes. The codec caps list sizes ({@link #HARD_MAX_NODES}, {@link #HARD_MAX_WIRES}) so a bad payload cannot
 * allocate much; the configured size limit is the compiler's.
 *
 * <p>
 * A rule that uses sub-rules ({@link SubRule}) also saves {@code "subrules": [...]}: a copy of every sub-rule its
 * sub-rule nodes run, nested ones included, so the rule runs, travels in items and exports and loads on its own. The
 * field is left out when there are none, so rules without sub-rules save byte for byte as before.
 *
 * <p>
 * Sticky notes and wire reroute points ({@link CanvasLayout}) save as {@code "notes"} and {@code "reroutes"}, also only
 * when there are any; the compiler ignores them. Reroutes of wires that are not in the graph are dropped on load.
 *
 * @param <K>
 *            what item settings hold
 * @param nodes
 *            the nodes
 * @param wires
 *            the wires
 * @param groups
 *            the editor's titled frames around nodes; empty for most rules
 * @param subRules
 *            the sub-rules this rule's sub-rule nodes run, by id; empty for most rules and always for a sub-rule's own
 *            body
 * @param layout
 *            the canvas's sticky notes and wire reroute points; empty for most rules
 */
public record LogicGraph<K>(List<LogicNode<K>> nodes, List<Wire> wires, List<NodeGroup> groups,
        List<SubRule<K>> subRules, CanvasLayout layout) {
    /** The format version this code writes. */
    public static final int FORMAT_VERSION = 1;
    /** Most nodes the codec reads, whatever the config allows. */
    public static final int HARD_MAX_NODES = 1024;
    /** Most wires the codec reads. */
    public static final int HARD_MAX_WIRES = 4096;

    public LogicGraph {
        nodes = List.copyOf(nodes);
        wires = List.copyOf(wires);
        groups = List.copyOf(groups);
        subRules = List.copyOf(subRules);
    }

    /** A graph without notes or reroutes. */
    public LogicGraph(List<LogicNode<K>> nodes, List<Wire> wires, List<NodeGroup> groups, List<SubRule<K>> subRules) {
        this(nodes, wires, groups, subRules, CanvasLayout.EMPTY);
    }

    /** A graph without groups or sub-rules. */
    public LogicGraph(List<LogicNode<K>> nodes, List<Wire> wires) {
        this(nodes, wires, List.of(), List.of());
    }

    /** A graph without sub-rules. */
    public LogicGraph(List<LogicNode<K>> nodes, List<Wire> wires, List<NodeGroup> groups) {
        this(nodes, wires, groups, List.of());
    }

    public static <K> LogicGraph<K> empty() {
        return new LogicGraph<>(List.of(), List.of());
    }

    /** The codec of graphs whose item settings use {@code itemCodec}. */
    public static <K> Codec<LogicGraph<K>> codec(Codec<K> itemCodec) {
        Codec<LogicNode<K>> node = nodeCodec(itemCodec);
        Codec<SubRule<K>> subRule = SubRule.codec(node);
        Codec<Integer> version = Codec.INT.validate(value -> value >= 1 && value <= FORMAT_VERSION
                ? DataResult.success(value)
                : DataResult.error(() -> "Logic graph format " + value + " is not supported"));
        return RecordCodecBuilder.create(instance -> instance
                .group(version.fieldOf("version").forGetter(graph -> FORMAT_VERSION),
                        node.listOf(0, HARD_MAX_NODES).optionalFieldOf("nodes", List.of()).forGetter(LogicGraph::nodes),
                        Wire.CODEC.listOf(0, HARD_MAX_WIRES).optionalFieldOf("wires", List.of())
                                .forGetter(LogicGraph::wires),
                        NodeGroup.CODEC.listOf(0, NodeGroup.HARD_MAX).optionalFieldOf("groups", List.of())
                                .forGetter(LogicGraph::groups),
                        subRule.listOf(0, SubRule.HARD_MAX).optionalFieldOf("subrules", List.of())
                                .forGetter(LogicGraph::subRules),
                        CanvasLayout.MAP_CODEC.forGetter(LogicGraph::layout))
                .apply(instance, (formatVersion, nodes, wires, groups, subRules, layout) -> new LogicGraph<>(nodes,
                        wires, NodeGroup.pruned(groups, nodes), subRules, layout.pruned(wires))));
    }

    /** The codec of one node whose item settings use {@code itemCodec}. */
    static <K> Codec<LogicNode<K>> nodeCodec(Codec<K> itemCodec) {
        Codec<NodeSettings<K>> settings = NodeSettings.codec(itemCodec);
        return RecordCodecBuilder.create(instance -> instance
                .group(Codec.INT.fieldOf("id").forGetter(LogicNode::id),
                        NodeTypes.CODEC.fieldOf("type").forGetter(LogicNode::type),
                        Codec.INT.optionalFieldOf("x", 0).forGetter(LogicNode::x),
                        Codec.INT.optionalFieldOf("y", 0).forGetter(LogicNode::y),
                        settings.optionalFieldOf("settings", NodeSettings.empty()).forGetter(LogicNode::settings))
                .apply(instance, LogicNode::new));
    }

    /** The node with id {@code id}, or null. */
    @org.jspecify.annotations.Nullable
    public LogicNode<K> node(int id) {
        for (LogicNode<K> node : nodes) {
            if (node.id() == id) {
                return node;
            }
        }
        return null;
    }

    /** The sub-rule with id {@code id}, or empty. */
    public Optional<SubRule<K>> subRule(long id) {
        for (SubRule<K> rule : subRules) {
            if (rule.id() == id) {
                return Optional.of(rule);
            }
        }
        return Optional.empty();
    }

    /** A copy with {@code value} as its sub-rules. */
    public LogicGraph<K> withSubRules(List<SubRule<K>> value) {
        return new LogicGraph<>(nodes, wires, groups, value, layout);
    }

    /** A copy with {@code value} as its notes and reroutes, without reroutes of wires it does not have. */
    public LogicGraph<K> withLayout(CanvasLayout value) {
        return new LogicGraph<>(nodes, wires, groups, subRules, value.pruned(wires));
    }

    /** A copy with {@code node} added. */
    public LogicGraph<K> with(LogicNode<K> node) {
        List<LogicNode<K>> copy = new ArrayList<>(nodes);
        copy.add(node);
        return new LogicGraph<>(copy, wires, groups, subRules, layout);
    }

    /** A copy with {@code wire} added. */
    public LogicGraph<K> with(Wire wire) {
        List<Wire> copy = new ArrayList<>(wires);
        copy.add(wire);
        return new LogicGraph<>(nodes, copy, groups, subRules, layout);
    }
}
