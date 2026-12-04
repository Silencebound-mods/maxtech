package dev.silencebound.maxtech.lib.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.jspecify.annotations.Nullable;

/**
 * Sub-rules (canvas batch 2): making part of a rule into a {@link SubRule}, the ports of the node that runs it, and
 * inlining sub-rules when a rule compiles. Pure; safe on any thread.
 *
 * <p>
 * A sub-rule's body holds "Sub-rule input" and "Sub-rule output" nodes. Each is a port of the sub-rule node, called
 * {@code in<id>} or {@code out<id>} after the boundary node's id, so a port keeps its wires when other ports come or
 * go. The node's ports are written into its settings ({@link #callSettings}) so the editor and the compiler see them
 * without the sub-rule itself.
 *
 * <p>
 * Running: {@link LogicCompiler} calls {@link #expand} first. Every sub-rule node is replaced by a copy of its body,
 * with the wires that went into and out of the node joined to the nodes inside; the boundary nodes disappear. A rule
 * using a sub-rule therefore runs exactly as the inlined graph, costs what the inlined nodes cost, and needs no work
 * per run. The copies get negative ids made from the sub-rule node's id and the body node's id, so their memory stays
 * with them across saves. Sub-rules that end up running themselves are refused before anything is inlined (the loop
 * check "Run another rule" uses, {@link RuleCalls#loops}); nesting stops at {@link #MAX_DEPTH} and the inlined rule at
 * the node limit.
 */
public final class SubRules {
    /** The sub-rule node's type id. */
    public static final String CALL_TYPE = "subrule";
    /** The sub-rule node's setting holding the sub-rule's id. */
    public static final String ID = "subrule";
    /** The sub-rule node's setting holding a copy of the sub-rule's name, and a boundary node's name setting. */
    public static final String NAME = "name";
    /** A boundary node's kind setting. */
    public static final String KIND = "kind";
    /** How deep sub-rules nest: a rule's sub-rule may use sub-rules this many levels down, counting itself. */
    public static final int MAX_DEPTH = 4;
    /** Most inputs, and most outputs, a sub-rule has. */
    public static final int MAX_PORTS = 8;
    /** The longest port name kept. */
    public static final int MAX_PORT_NAME = 16;
    /** The kinds a boundary node's kind setting offers, in choice order; its ports are declared in this order. */
    private static final PortType[] KINDS = {PortType.NUMBER, PortType.YES_NO, PortType.EVENT, PortType.ITEM,
            PortType.LABEL, PortType.LIST, PortType.TEXT};
    private static final String[] KIND_IDS = {"number", "yes_no", "event", "item", "label", "list", "text"};
    private static final String[] KIND_ENGLISH = {"Number", "Yes/no", "Trigger", "Item", "Label", "A list", "Text"};
    private static final String INPUT = "in";
    private static final String OUTPUT = "out";
    /** Parsed ports of sub-rule nodes by their settings; cleared when it grows past {@link #CACHE_SIZE}. */
    private static final Map<NodeSettings<?>, List<List<Port>>> PORTS = new ConcurrentHashMap<>();
    private static final int CACHE_SIZE = 256;

    // Problems, shown on the sub-rule node.
    public static final String MISSING = LogicLang.add("error.subrule_missing",
            "This sub-rule is missing from the rule; make it again");
    public static final String LOOP = LogicLang.add("error.subrule_loop", "This sub-rule ends up running itself");
    public static final String TOO_DEEP = LogicLang.add("error.subrule_depth", "Sub-rules nest at most %s deep");
    public static final String FORBIDDEN = LogicLang.add("error.subrule_forbidden",
            "A sub-rule can't hold parameters, \"Run another rule\" or \"Run by another rule\" nodes");
    public static final String BROKEN = LogicLang.add("error.subrule_broken",
            "Something inside this sub-rule needs fixing; double-click to see it");
    public static final String OUTSIDE = LogicLang.add("error.subrule_outside", "This only works inside a sub-rule");
    /** Why a sub-rule cannot be made, or a rule's sub-rules are refused; the argument is a limit. */
    public static final String TOO_MANY_PORTS = LogicLang.add("error.subrule_ports",
            "A sub-rule has at most %s inputs and %s outputs");
    public static final String BAD_SELECTION = LogicLang.add("error.subrule_selection",
            "Pick nodes of this rule other than parameters, rule calls and sub-rule inputs or outputs");
    public static final String TOO_MANY = LogicLang.add("error.subrule_too_many", "A rule holds at most %s sub-rules");
    public static final String DAMAGED = LogicLang.add("error.subrule_damaged",
            "The rule's sub-rules are damaged; reopen the rule");

    private SubRules() {
    }

    // ---- node types

    /** One port per kind, all called {@code value}, for the boundary nodes' declarations. */
    static List<Port> kindPorts(boolean outputs) {
        List<Port> ports = new ArrayList<>(KINDS.length);
        for (PortType type : KINDS) {
            ports.add(outputs
                    ? Port.output(NodeTypes.VALUE, type, "Value")
                    : Port.optional(NodeTypes.VALUE, type, "Value"));
        }
        return ports;
    }

    /** A boundary node's settings: its name and kind. */
    static List<SettingSpec> boundarySettings() {
        String[] choices = new String[2 * KINDS.length];
        for (int i = 0; i < KINDS.length; i++) {
            choices[2 * i] = KIND_IDS[i];
            choices[2 * i + 1] = KIND_ENGLISH[i];
        }
        return List.of(SettingSpec.text(NAME, true, "Name"), SettingSpec.choice(KIND, "Kind", choices));
    }

    /** The kind a boundary node with {@code settings} picks, as an index into its declared ports. */
    static int kindIndex(NodeSettings<?> settings) {
        String id = settings.text(KIND).orElse("");
        for (int i = 0; i < KIND_IDS.length; i++) {
            if (KIND_IDS[i].equals(id)) {
                return i;
            }
        }
        return 0;
    }

    /** The kind setting's id for {@code type}. */
    public static String kindId(PortType type) {
        for (int i = 0; i < KINDS.length; i++) {
            if (KINDS[i] == type) {
                return KIND_IDS[i];
            }
        }
        return KIND_IDS[0];
    }

    /** The settings of a boundary node called {@code name} carrying {@code type}. */
    public static <K> NodeSettings<K> boundary(String name, PortType type) {
        return NodeSettings.<K>empty().withText(NAME, cleanName(name, MAX_PORT_NAME)).withText(KIND, kindId(type));
    }

    /**
     * {@code raw} fit for a name shown as a port or node title: control characters, the section sign and {@code %}
     * (port names are looked up as lang keys, which format {@code %}) removed, trimmed, cut to {@code max}.
     */
    public static String cleanName(String raw, int max) {
        StringBuilder out = new StringBuilder(Math.min(raw.length(), max + 8));
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (!Character.isISOControl(c) && c != '§' && c != '%') {
                out.append(c);
            }
        }
        String text = out.toString().strip();
        if (text.length() > max) {
            int end = Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max;
            text = text.substring(0, end).strip();
        }
        return text;
    }

    /** Whether {@code type} is one of the three sub-rule node types. */
    public static boolean subRuleType(NodeType type) {
        Op op = type.op();
        return op == Op.SUBRULE || op == Op.SUBRULE_INPUT || op == Op.SUBRULE_OUTPUT;
    }

    /** Whether a node of {@code type} may not be inside a sub-rule. */
    static boolean forbiddenInside(NodeType type) {
        Op op = type.op();
        return op == Op.PARAMETER || op == Op.RULE_CALLED || op == Op.RUN_RULE;
    }

    // ---- ports

    /**
     * One port of a sub-rule, from a boundary node of its body.
     *
     * @param node
     *            the boundary node's id in the body
     * @param input
     *            whether it brings a value in
     * @param type
     *            what it carries
     * @param name
     *            its name, as the player typed it
     * @param required
     *            for an input, whether a node inside needs the wire (a required input it feeds)
     */
    public record Boundary(int node, boolean input, PortType type, String name, boolean required) {
        /** The name of the sub-rule node's port. */
        public String port() {
            return (input ? INPUT : OUTPUT) + node;
        }
    }

    /** The ports of sub-rules with body {@code body}, inputs and outputs each from top to bottom on the canvas. */
    public static <K> List<Boundary> boundaries(LogicGraph<K> body) {
        List<LogicNode<K>> found = new ArrayList<>();
        for (LogicNode<K> node : body.nodes()) {
            Op op = node.type().op();
            if (op == Op.SUBRULE_INPUT || op == Op.SUBRULE_OUTPUT) {
                found.add(node);
            }
        }
        found.sort(Comparator.<LogicNode<K>>comparingInt(LogicNode::y).thenComparingInt(LogicNode::id));
        List<Boundary> out = new ArrayList<>(found.size());
        for (LogicNode<K> node : found) {
            boolean input = node.type().op() == Op.SUBRULE_INPUT;
            boolean required = false;
            if (input) {
                for (Wire wire : body.wires()) {
                    LogicNode<K> to = wire.from() == node.id() ? body.node(wire.to()) : null;
                    if (to != null) {
                        for (Port port : to.type().inputs(to.settings())) {
                            required |= port.name().equals(wire.input()) && port.required();
                        }
                    }
                }
            }
            out.add(new Boundary(node.id(), input, KINDS[kindIndex(node.settings())],
                    cleanName(node.settings().text(NAME).orElse(""), MAX_PORT_NAME), required));
        }
        return out;
    }

    /**
     * The settings of a node that runs {@code rule}: its id, its name and its ports, each as
     * {@code "<order>;<kind>;<required>;<name>"} under the port's name.
     */
    public static <K> NodeSettings<K> callSettings(SubRule<K> rule) {
        Map<String, SettingValue<K>> values = new HashMap<>();
        values.put(ID, new SettingValue.Num<>(rule.id()));
        values.put(NAME, new SettingValue.Text<>(rule.name()));
        int order = 0;
        for (Boundary boundary : boundaries(rule.body())) {
            values.put(boundary.port(), new SettingValue.Text<>(order++ + ";" + kindId(boundary.type()) + ";"
                    + (boundary.required() ? 1 : 0) + ";" + boundary.name()));
        }
        return new NodeSettings<>(values);
    }

    /** The id of the sub-rule a node with {@code settings} runs; 0 when none. */
    public static long id(NodeSettings<?> settings) {
        return settings.number(ID).orElse(0);
    }

    /**
     * The input ({@code inputs}) or output ports of a sub-rule node with {@code settings}, as {@link #callSettings}
     * wrote them. A port's name key is the player's name for it.
     */
    static List<Port> callPorts(NodeSettings<?> settings, boolean inputs) {
        List<List<Port>> both = PORTS.get(settings);
        if (both == null) {
            if (PORTS.size() >= CACHE_SIZE) {
                PORTS.clear();
            }
            both = parsePorts(settings);
            PORTS.put(settings, both);
        }
        return both.get(inputs ? 0 : 1);
    }

    private static List<List<Port>> parsePorts(NodeSettings<?> settings) {
        record Parsed(int order, Port port) {
        }
        List<Parsed> in = new ArrayList<>();
        List<Parsed> out = new ArrayList<>();
        for (Map.Entry<String, ? extends SettingValue<?>> entry : settings.values().entrySet()) {
            String key = entry.getKey();
            boolean input = key.startsWith(INPUT) && digits(key, INPUT.length());
            boolean output = key.startsWith(OUTPUT) && digits(key, OUTPUT.length());
            if (!(input || output) || !(entry.getValue() instanceof SettingValue.Text<?>(String text))) {
                continue;
            }
            String[] parts = text.split(";", 4);
            if (parts.length < 4 || !digits(parts[0], 0)) {
                continue;
            }
            int kind = -1;
            for (int i = 0; i < KIND_IDS.length; i++) {
                if (KIND_IDS[i].equals(parts[1])) {
                    kind = i;
                }
            }
            if (kind < 0 || parts[0].length() > 3) {
                continue;
            }
            String name = cleanName(parts[3], MAX_PORT_NAME);
            Port port = new Port(key, KINDS[kind], input && parts[2].equals("1"), 0, name.isEmpty() ? key : name);
            (input ? in : out).add(new Parsed(Integer.parseInt(parts[0]), port));
        }
        Comparator<Parsed> order = Comparator.comparingInt(Parsed::order);
        in.sort(order);
        out.sort(order);
        List<Port> inPorts = new ArrayList<>(in.size());
        for (Parsed parsed : in) {
            inPorts.add(parsed.port());
        }
        List<Port> outPorts = new ArrayList<>(out.size());
        for (Parsed parsed : out) {
            outPorts.add(parsed.port());
        }
        return List.of(List.copyOf(inPorts), List.copyOf(outPorts));
    }

    private static boolean digits(String text, int from) {
        if (text.length() <= from) {
            return false;
        }
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    // ---- inlining

    /**
     * A rule with its sub-rules inlined.
     *
     * @param <K>
     *            what items are
     * @param graph
     *            the rule with every sub-rule node replaced by its body; the rule itself when it has none
     * @param errors
     *            problems with the sub-rules, per node of the rule; when there are any, {@code graph} is incomplete
     * @param origin
     *            for each node copied from a sub-rule, the id of the rule's own sub-rule node it came from
     */
    public record Expanded<K>(LogicGraph<K> graph, List<GraphError> errors, Map<Integer, Integer> origin) {
        public Expanded {
            errors = List.copyOf(errors);
            origin = Map.copyOf(origin);
        }
    }

    /** Whether {@code graph} has any sub-rule, sub-rule input or sub-rule output node. */
    public static <K> boolean uses(LogicGraph<K> graph) {
        for (LogicNode<K> node : graph.nodes()) {
            if (subRuleType(node.type())) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code graph} with its sub-rules inlined, stopping with an error once it holds more than {@code maxNodes} nodes.
     * Allocates; run it when a rule compiles, never per run.
     */
    public static <K> Expanded<K> expand(LogicGraph<K> graph, int maxNodes) {
        if (!uses(graph)) {
            return new Expanded<>(graph, List.of(), Map.of());
        }
        List<GraphError> errors = new ArrayList<>();
        for (LogicNode<K> node : graph.nodes()) {
            Op op = node.type().op();
            if (op == Op.SUBRULE_INPUT || op == Op.SUBRULE_OUTPUT) {
                errors.add(GraphError.node(node.id(), OUTSIDE));
            }
        }
        int[] loop = loops(graph.subRules());
        Map<Long, Integer> index = new HashMap<>();
        for (int i = 0; i < graph.subRules().size(); i++) {
            index.putIfAbsent(graph.subRules().get(i).id(), i);
        }
        List<LogicNode<K>> nodes = new ArrayList<>(graph.nodes());
        List<Wire> wires = new ArrayList<>(graph.wires());
        Set<Integer> ids = new HashSet<>();
        for (LogicNode<K> node : nodes) {
            ids.add(node.id());
        }
        Map<Integer, Integer> origin = new HashMap<>();
        Map<Integer, Integer> depth = new HashMap<>();
        int i = 0;
        while (i < nodes.size()) {
            LogicNode<K> call = nodes.get(i);
            if (call.type().op() != Op.SUBRULE) {
                i++;
                continue;
            }
            int top = origin.getOrDefault(call.id(), call.id());
            int level = depth.getOrDefault(call.id(), 0);
            Integer at = index.get(id(call.settings()));
            nodes.remove(i);
            if (at == null) {
                errors.add(GraphError.node(top, level == 0 ? MISSING : BROKEN));
                continue;
            }
            if (loop[at] >= 0) {
                errors.add(GraphError.node(top, LOOP));
                continue;
            }
            if (level >= MAX_DEPTH) {
                errors.add(new GraphError(top, "", TOO_DEEP, Integer.toString(MAX_DEPTH)));
                continue;
            }
            inline(call, graph.subRules().get(at).body(), top, level, nodes, wires, ids, origin, depth, errors);
            if (nodes.size() > maxNodes) {
                errors.add(GraphError.graph(LogicLang.TOO_MANY_NODES, Integer.toString(maxNodes)));
                break;
            }
        }
        return new Expanded<>(new LogicGraph<>(nodes, wires, graph.groups()), dedupe(errors), origin);
    }

    /** {@code errors} with repeats removed, in order. */
    private static List<GraphError> dedupe(List<GraphError> errors) {
        return List.copyOf(new LinkedHashSet<>(errors));
    }

    /**
     * Replaces sub-rule node {@code call} (already removed from {@code nodes}) by a copy of {@code body}: copies its
     * nodes but the boundary nodes, and joins the wires that went into and out of {@code call} to the nodes inside.
     */
    private static <K> void inline(LogicNode<K> call, LogicGraph<K> body, int top, int level, List<LogicNode<K>> nodes,
            List<Wire> wires, Set<Integer> ids, Map<Integer, Integer> origin, Map<Integer, Integer> depth,
            List<GraphError> errors) {
        Map<String, Boundary> ports = new HashMap<>();
        for (Boundary boundary : boundaries(body)) {
            ports.put(boundary.port(), boundary);
        }
        Map<String, Wire> feeders = new HashMap<>();
        Map<String, List<Wire>> fed = new HashMap<>();
        Set<String> rejected = new HashSet<>();
        boolean bad = false;
        for (int w = wires.size() - 1; w >= 0; w--) {
            Wire wire = wires.get(w);
            if (wire.to() == call.id()) {
                wires.remove(w);
                Boundary port = ports.get(wire.input());
                if (port == null || !port.input()) {
                    errors.add(level == 0
                            ? GraphError.port(call.id(), wire.input(), LogicLang.UNKNOWN_PORT)
                            : GraphError.node(top, BROKEN));
                    bad = true;
                    continue;
                }
                PortType from = outputType(nodes, wire);
                if (from != null && from != port.type()) {
                    errors.add(level == 0
                            ? GraphError.port(call.id(), wire.input(), port.type().wrongTypeKey())
                            : GraphError.node(top, BROKEN));
                    // Wired, if wrongly: as in the compiler, the input does not also say it needs a wire.
                    rejected.add(wire.input());
                    bad = true;
                    continue;
                }
                feeders.put(wire.input(), wire);
            } else if (wire.from() == call.id()) {
                wires.remove(w);
                Boundary port = ports.get(wire.output());
                if (port == null || port.input()) {
                    errors.add(level == 0
                            ? GraphError.node(call.id(), LogicLang.UNKNOWN_PORT)
                            : GraphError.node(top, BROKEN));
                    bad = true;
                    continue;
                }
                fed.computeIfAbsent(wire.output(), name -> new ArrayList<>()).add(wire);
            }
        }
        for (Boundary port : ports.values()) {
            if (port.input() && port.required() && !feeders.containsKey(port.port())
                    && !rejected.contains(port.port())) {
                errors.add(level == 0
                        ? GraphError.port(call.id(), port.port(), port.type().connectKey())
                        : GraphError.node(top, BROKEN));
                bad = true;
            }
        }
        Map<Integer, Integer> copies = new HashMap<>();
        Set<Integer> boundaryIds = new HashSet<>();
        for (LogicNode<K> node : body.nodes()) {
            if (forbiddenInside(node.type())) {
                errors.add(GraphError.node(top, FORBIDDEN));
                return;
            }
            Op op = node.type().op();
            if (op == Op.SUBRULE_INPUT || op == Op.SUBRULE_OUTPUT) {
                boundaryIds.add(node.id());
                continue;
            }
            if (copies.containsKey(node.id())) {
                errors.add(GraphError.node(top, BROKEN));
                return;
            }
            int copy = freshId(call.id(), node.id(), ids);
            copies.put(node.id(), copy);
            nodes.add(new LogicNode<>(copy, node.type(), call.x(), call.y(), node.settings()));
            origin.put(copy, top);
            depth.put(copy, level + 1);
        }
        if (bad) {
            return;
        }
        for (Wire wire : body.wires()) {
            boolean fromBoundary = boundaryIds.contains(wire.from());
            boolean toBoundary = boundaryIds.contains(wire.to());
            int from = copies.getOrDefault(wire.from(), 0);
            int to = copies.getOrDefault(wire.to(), 0);
            if ((!fromBoundary && !copies.containsKey(wire.from()))
                    || (!toBoundary && !copies.containsKey(wire.to()))) {
                errors.add(GraphError.node(top, BROKEN));
                return;
            }
            if (!fromBoundary && !toBoundary) {
                wires.add(new Wire(from, wire.output(), to, wire.input()));
                continue;
            }
            Wire feeder = fromBoundary ? feeders.get(INPUT + wire.from()) : null;
            if (fromBoundary && feeder == null) {
                // An unwired input: the nodes inside read their own settings, as when nothing is wired to them.
                continue;
            }
            int source = feeder != null ? feeder.from() : from;
            String output = feeder != null ? feeder.output() : wire.output();
            if (!toBoundary) {
                wires.add(new Wire(source, output, to, wire.input()));
                continue;
            }
            for (Wire out : fed.getOrDefault(OUTPUT + wire.to(), List.of())) {
                wires.add(new Wire(source, output, out.to(), out.input()));
            }
        }
    }

    /** The type of the output {@code wire} comes from among {@code nodes}; null when there is no such port. */
    private static <K> @Nullable PortType outputType(List<LogicNode<K>> nodes, Wire wire) {
        for (LogicNode<K> node : nodes) {
            if (node.id() == wire.from()) {
                for (Port port : node.type().outputs(node.settings())) {
                    if (port.name().equals(wire.output())) {
                        return port.type();
                    }
                }
                return null;
            }
        }
        return null;
    }

    /**
     * An id for the copy of body node {@code inner} inlined for sub-rule node {@code call}: negative (rules' own nodes
     * are positive), never {@link GraphError#GRAPH}, the same for the same two ids unless taken, and added to
     * {@code ids}.
     */
    static int freshId(int call, int inner, Set<Integer> ids) {
        long z = ((long) call << 32 | (inner & 0xffffffffL)) + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        int id = (int) z | Integer.MIN_VALUE;
        while (id == GraphError.GRAPH || ids.contains(id)) {
            id = id == Integer.MIN_VALUE ? -2 : id - 1;
        }
        ids.add(id);
        return id;
    }

    /**
     * Per sub-rule of {@code rules}, the loop of sub-rules running each other it is on, or -1
     * ({@link RuleCalls#loops}). A sub-rule naming an id no sub-rule has calls nothing.
     */
    static <K> int[] loops(List<SubRule<K>> rules) {
        Map<Long, Integer> index = new HashMap<>();
        for (int i = 0; i < rules.size(); i++) {
            index.putIfAbsent(rules.get(i).id(), i);
        }
        int[][] calls = new int[rules.size()][];
        for (int i = 0; i < rules.size(); i++) {
            List<Integer> to = new ArrayList<>();
            for (LogicNode<K> node : rules.get(i).body().nodes()) {
                if (node.type().op() == Op.SUBRULE) {
                    to.add(index.getOrDefault(id(node.settings()), -1));
                }
            }
            calls[i] = to.stream().mapToInt(Integer::intValue).toArray();
        }
        return RuleCalls.loops(calls);
    }

    /**
     * The errors of a compile of the inlined rule as the rule's own nodes show them: an error on a node copied from a
     * sub-rule becomes one {@link #BROKEN} on the sub-rule node it came from.
     */
    static List<GraphError> outside(List<GraphError> errors, Map<Integer, Integer> origin) {
        List<GraphError> out = new ArrayList<>(errors.size());
        Set<Integer> marked = new HashSet<>();
        for (GraphError error : errors) {
            Integer top = origin.get(error.node());
            if (top == null) {
                out.add(error);
            } else if (marked.add(top)) {
                out.add(GraphError.node(top, BROKEN));
            }
        }
        return out;
    }

    // ---- making and keeping sub-rules

    /**
     * What {@link #extract} made.
     *
     * @param <K>
     *            what items are
     * @param graph
     *            the rule with the selection replaced by the new sub-rule node
     * @param node
     *            the new sub-rule node's id
     * @param rule
     *            the new sub-rule
     */
    public record Extracted<K>(LogicGraph<K> graph, int node, SubRule<K> rule) {
    }

    /**
     * Makes the nodes {@code selected} of {@code graph} into a sub-rule with id {@code id} called {@code name}, and
     * puts a node running it in their place. Each output outside the selection that feeds nodes inside becomes one
     * input, named after that output; each output inside that feeds nodes outside becomes one output. Wires inside stay
     * in the body with their bends; notes stay outside. Empty with a reason ({@link #BAD_SELECTION},
     * {@link #TOO_MANY_PORTS}, {@link #TOO_MANY}) when the selection is empty, holds a node that cannot be in a
     * sub-rule or would need more than {@link #MAX_PORTS} ports a side.
     */
    public static <K> Result<K> extract(LogicGraph<K> graph, Collection<Integer> selected, long id, String name) {
        Set<Integer> inside = new HashSet<>();
        int maxId = 0;
        long sumX = 0;
        long sumY = 0;
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        for (LogicNode<K> node : graph.nodes()) {
            maxId = Math.max(maxId, node.id());
            if (!selected.contains(node.id())) {
                continue;
            }
            Op op = node.type().op();
            if (forbiddenInside(node.type()) || op == Op.SUBRULE_INPUT || op == Op.SUBRULE_OUTPUT) {
                return Result.refused(BAD_SELECTION);
            }
            inside.add(node.id());
            sumX += node.x();
            sumY += node.y();
            minX = Math.min(minX, node.x());
            minY = Math.min(minY, node.y());
            maxX = Math.max(maxX, node.x());
        }
        if (inside.isEmpty() || id == 0) {
            return Result.refused(BAD_SELECTION);
        }
        if (graph.subRules().size() >= SubRule.HARD_MAX) {
            return Result.refused(TOO_MANY, Integer.toString(SubRule.HARD_MAX));
        }
        List<LogicNode<K>> body = new ArrayList<>();
        List<LogicNode<K>> outer = new ArrayList<>();
        int nextInner = 0;
        for (LogicNode<K> node : graph.nodes()) {
            if (inside.contains(node.id())) {
                body.add(node);
                nextInner = Math.max(nextInner, node.id());
            } else {
                outer.add(node);
            }
        }
        nextInner++;
        // Inputs by outside source, outputs by inside source, in the order the wires come.
        Map<String, Integer> inputs = new LinkedHashMap<>();
        Map<String, Integer> outputs = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        List<Wire> bodyWires = new ArrayList<>();
        // The wires that move inside as they are, whose bends go with them (boundary wires are new and may share an
        // id).
        List<Wire> movedWires = new ArrayList<>();
        List<Wire> outerWires = new ArrayList<>();
        List<LogicNode<K>> boundaryNodes = new ArrayList<>();
        int call = maxId + 1;
        int inY = minY;
        int outY = minY;
        for (Wire wire : graph.wires()) {
            boolean from = inside.contains(wire.from());
            boolean to = inside.contains(wire.to());
            if (from && to) {
                bodyWires.add(wire);
                movedWires.add(wire);
            } else if (!from && !to) {
                outerWires.add(wire);
            } else {
                String source = wire.from() + "/" + wire.output();
                LogicNode<K> sourceNode = graph.node(wire.from());
                PortType type = sourceNode == null ? null : outputPort(sourceNode, wire.output());
                if (type == null) {
                    return Result.refused(BAD_SELECTION);
                }
                Map<String, Integer> side = to ? inputs : outputs;
                Integer boundary = side.get(source);
                if (boundary == null) {
                    if (side.size() >= MAX_PORTS) {
                        return Result.refused(TOO_MANY_PORTS, Integer.toString(MAX_PORTS), Integer.toString(MAX_PORTS));
                    }
                    boundary = nextInner++;
                    side.put(source, boundary);
                    String port = unique(cleanName(wire.output(), MAX_PORT_NAME), names);
                    NodeType kind = to ? NodeTypes.SUBRULE_INPUT : NodeTypes.SUBRULE_OUTPUT;
                    int x = to ? minX - 120 : maxX + 120;
                    int y = to ? inY : outY;
                    if (to) {
                        inY += 40;
                    } else {
                        outY += 40;
                    }
                    boundaryNodes.add(new LogicNode<>(boundary, kind, x, y, boundary(port, type)));
                    if (!to) {
                        bodyWires.add(new Wire(wire.from(), wire.output(), boundary, NodeTypes.VALUE));
                    } else {
                        outerWires.add(new Wire(wire.from(), wire.output(), call, INPUT + boundary));
                    }
                }
                if (to) {
                    bodyWires.add(new Wire(boundary, NodeTypes.VALUE, wire.to(), wire.input()));
                } else {
                    outerWires.add(new Wire(call, OUTPUT + boundary, wire.to(), wire.input()));
                }
            }
        }
        body.addAll(boundaryNodes);
        SubRule<K> rule = new SubRule<>(id,
                cleanName(name, SubRule.MAX_NAME).isEmpty() ? "Sub-rule" : cleanName(name, SubRule.MAX_NAME),
                new LogicGraph<>(body, bodyWires, List.of(), List.of(),
                        new CanvasLayout(List.of(), graph.layout().reroutes()).pruned(movedWires)));
        int x = (int) (sumX / inside.size());
        int y = (int) (sumY / inside.size());
        outer.add(new LogicNode<>(call, NodeTypes.SUBRULE, x, y, callSettings(rule)));
        List<SubRule<K>> rules = new ArrayList<>(graph.subRules());
        rules.add(rule);
        LogicGraph<K> made = new LogicGraph<>(outer, outerWires, NodeGroup.pruned(graph.groups(), outer), rules,
                graph.layout().pruned(outerWires));
        return Result.made(new Extracted<>(made, call, rule));
    }

    /** What {@link #extract} did: made a sub-rule, or refused with a lang key. */
    public record Result<K>(Optional<Extracted<K>> made, String refused, List<String> args) {
        static <K> Result<K> made(Extracted<K> made) {
            return new Result<>(Optional.of(made), "", List.of());
        }

        static <K> Result<K> refused(String key, String... args) {
            return new Result<>(Optional.empty(), key, List.of(args));
        }
    }

    private static <K> @Nullable PortType outputPort(LogicNode<K> node, String name) {
        for (Port port : node.type().outputs(node.settings())) {
            if (port.name().equals(name)) {
                return port.type();
            }
        }
        return null;
    }

    private static String unique(String base, Set<String> taken) {
        String name = base.isEmpty() ? "value" : base;
        String lower = name.toLowerCase(Locale.ROOT);
        int n = 2;
        while (!taken.add(lower)) {
            String suffix = " " + n++;
            name = (base.length() + suffix.length() > MAX_PORT_NAME
                    ? base.substring(0, MAX_PORT_NAME - suffix.length())
                    : base) + suffix;
            lower = name.toLowerCase(Locale.ROOT);
        }
        return name;
    }

    /**
     * {@code graph} without the sub-rules none of its sub-rule nodes runs, directly or through other sub-rules; the
     * same graph when it keeps them all.
     */
    public static <K> LogicGraph<K> pruned(LogicGraph<K> graph) {
        if (graph.subRules().isEmpty()) {
            return graph;
        }
        Set<Long> used = new HashSet<>();
        List<LogicGraph<K>> open = new ArrayList<>();
        open.add(graph);
        while (!open.isEmpty()) {
            LogicGraph<K> next = open.remove(open.size() - 1);
            for (LogicNode<K> node : next.nodes()) {
                long id = node.type().op() == Op.SUBRULE ? id(node.settings()) : 0;
                if (id != 0 && used.add(id)) {
                    graph.subRule(id).ifPresent(rule -> open.add(rule.body()));
                }
            }
        }
        List<SubRule<K>> kept = new ArrayList<>(graph.subRules().size());
        Set<Long> seen = new HashSet<>();
        for (SubRule<K> rule : graph.subRules()) {
            if (used.contains(rule.id()) && seen.add(rule.id())) {
                kept.add(rule);
            }
        }
        return kept.size() == graph.subRules().size() ? graph : graph.withSubRules(kept);
    }

    /**
     * Why the host should refuse {@code graph}'s sub-rules from a client, as a lang key with its arguments; empty when
     * they are fine. Checks what the codec does not: two sub-rules with one id, a body over {@code maxNodes} nodes,
     * more than {@link #MAX_PORTS} inputs or outputs, a sub-rule node or boundary node inside a body naming no sub-rule
     * of the rule, a name {@link #cleanName} would change (the editor only sends clean ones).
     */
    public static <K> Optional<List<String>> check(LogicGraph<K> graph, int maxNodes) {
        Set<Long> ids = new HashSet<>();
        for (SubRule<K> rule : graph.subRules()) {
            if (!ids.add(rule.id()) || !cleanName(rule.name(), SubRule.MAX_NAME).equals(rule.name())) {
                return Optional.of(List.of(DAMAGED));
            }
        }
        for (SubRule<K> rule : graph.subRules()) {
            if (rule.body().nodes().size() > maxNodes) {
                return Optional.of(List.of(LogicLang.TOO_MANY_NODES, Integer.toString(maxNodes)));
            }
            int in = 0;
            int out = 0;
            for (LogicNode<K> node : rule.body().nodes()) {
                Op op = node.type().op();
                in += op == Op.SUBRULE_INPUT ? 1 : 0;
                out += op == Op.SUBRULE_OUTPUT ? 1 : 0;
                if (op == Op.SUBRULE && !ids.contains(id(node.settings()))) {
                    return Optional.of(List.of(DAMAGED));
                }
            }
            if (in > MAX_PORTS || out > MAX_PORTS) {
                return Optional.of(List.of(TOO_MANY_PORTS, Integer.toString(MAX_PORTS), Integer.toString(MAX_PORTS)));
            }
        }
        return Optional.empty();
    }

    /**
     * {@code graph} with the settings of every sub-rule node (in the rule and inside its sub-rules) written again from
     * the sub-rule it runs, so its ports and name follow the sub-rule; the same graph when none changes. Wires to ports
     * the sub-rule no longer has stay, and the compiler points them out.
     */
    public static <K> LogicGraph<K> refreshCalls(LogicGraph<K> graph) {
        List<LogicNode<K>> nodes = refreshed(graph.nodes(), graph);
        List<SubRule<K>> rules = new ArrayList<>(graph.subRules().size());
        boolean changed = nodes != null;
        for (SubRule<K> rule : graph.subRules()) {
            List<LogicNode<K>> inner = refreshed(rule.body().nodes(), graph);
            changed |= inner != null;
            rules.add(inner == null
                    ? rule
                    : rule.withBody(new LogicGraph<>(inner, rule.body().wires(), rule.body().groups(), List.of(),
                            rule.body().layout())));
        }
        return changed
                ? new LogicGraph<>(nodes != null ? nodes : graph.nodes(), graph.wires(), graph.groups(), rules,
                        graph.layout())
                : graph;
    }

    /** {@code nodes} with their sub-rule nodes' settings written again; null when none changes. */
    private static <K> @Nullable List<LogicNode<K>> refreshed(List<LogicNode<K>> nodes, LogicGraph<K> graph) {
        List<LogicNode<K>> out = null;
        for (int i = 0; i < nodes.size(); i++) {
            LogicNode<K> node = nodes.get(i);
            if (node.type().op() != Op.SUBRULE) {
                continue;
            }
            Optional<SubRule<K>> rule = graph.subRule(id(node.settings()));
            if (rule.isEmpty()) {
                continue;
            }
            NodeSettings<K> settings = callSettings(rule.get());
            if (!settings.equals(node.settings())) {
                if (out == null) {
                    out = new ArrayList<>(nodes);
                }
                out.set(i, node.withSettings(settings));
            }
        }
        return out;
    }

    /**
     * {@code graph} with each of its sub-rules that {@code updates} has (by id) replaced by that version unless the
     * graph's own is newer ({@link SubRule#rev}), and its sub-rule nodes following them ({@link #refreshCalls}); the
     * same graph when nothing changes.
     */
    public static <K> LogicGraph<K> withVersions(LogicGraph<K> graph, Map<Long, SubRule<K>> updates) {
        if (graph.subRules().isEmpty() || updates.isEmpty()) {
            return graph;
        }
        List<SubRule<K>> rules = new ArrayList<>(graph.subRules().size());
        boolean changed = false;
        for (SubRule<K> rule : graph.subRules()) {
            SubRule<K> update = updates.get(rule.id());
            if (update != null && !update.equals(rule) && update.rev() >= rule.rev()) {
                rules.add(update);
                changed = true;
            } else {
                rules.add(rule);
            }
        }
        return changed ? refreshCalls(graph.withSubRules(rules)) : graph;
    }

    /**
     * A rule saved from the editor, set against the sub-rules of its network ({@code library}, by id; only what the
     * saving player may see). Per sub-rule whose name or body differs from the library's version: one the player
     * changed in this edit ({@code edited}) is kept with a revision above both and returned in {@link Saved#changed},
     * so the host carries it to the network's other rules; one the player did not change keeps whichever version has
     * the higher revision, the library's on a tie, so a rule saved from an editor opened before someone else changed a
     * sub-rule does not undo that change, and the newer of two versions that met when networks joined wins (and is
     * returned in {@link Saved#changed} too when it is the rule's own). The outcome depends on revisions only, never on
     * the order of the network's devices. Sub-rules the library does not have are new and kept; sub-rules a version
     * taken from the library runs that the rule lacks are brought along. Unused sub-rules are dropped first
     * ({@link #pruned}).
     */
    public static <K> Saved<K> reconcile(LogicGraph<K> graph, Map<Long, SubRule<K>> library, Set<Long> edited) {
        LogicGraph<K> kept = pruned(graph);
        Map<Long, SubRule<K>> changed = new LinkedHashMap<>();
        Map<Long, SubRule<K>> take = new HashMap<>();
        List<SubRule<K>> rules = new ArrayList<>(kept.subRules().size());
        boolean bumped = false;
        for (SubRule<K> rule : kept.subRules()) {
            SubRule<K> known = library.get(rule.id());
            if (known == null || known.sameContent(rule)) {
                rules.add(known != null && known.rev() > rule.rev() ? known : rule);
                bumped |= known != null && known.rev() > rule.rev();
                continue;
            }
            if (edited.contains(rule.id())) {
                SubRule<K> next = rule.withRev(Math.max(known.rev(), rule.rev()) + 1);
                changed.put(rule.id(), next);
                rules.add(next);
                bumped = true;
            } else if (rule.rev() > known.rev()) {
                changed.put(rule.id(), rule);
                rules.add(rule);
            } else {
                take.put(rule.id(), known);
                rules.add(rule);
            }
        }
        LogicGraph<K> result = bumped ? kept.withSubRules(rules) : kept;
        result = refreshCalls(withVersions(result, take));
        // A library version may use sub-rules this rule did not have yet: bring them along.
        result = withMissing(result, library);
        return new Saved<>(result, changed);
    }

    /**
     * {@code graph}, another rule on the network, with the sub-rules a save changed ({@code updates}, by id) in place
     * of its own older versions, plus the sub-rules those run that it lacks, taken from {@code source} (the saved
     * rule's sub-rules). Empty when the graph uses none of {@code updates} or would end up broken: a sub-rule it runs
     * missing, sub-rules running each other, nesting deeper than {@link #MAX_DEPTH}, more than {@link SubRule#HARD_MAX}
     * sub-rules, or anything {@link #check} refuses.
     */
    public static <K> Optional<LogicGraph<K>> carry(LogicGraph<K> graph, Map<Long, SubRule<K>> updates,
            Map<Long, SubRule<K>> source, int maxNodes) {
        LogicGraph<K> after = withVersions(graph, updates);
        if (after.equals(graph)) {
            return Optional.empty();
        }
        after = withMissing(after, source);
        if (!whole(after) || check(after, maxNodes).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(after);
    }

    /**
     * Whether every sub-rule {@code graph} runs (directly or through others) is there, none runs itself and none nests
     * deeper than {@link #MAX_DEPTH}.
     */
    static <K> boolean whole(LogicGraph<K> graph) {
        List<SubRule<K>> rules = graph.subRules();
        if (rules.size() > SubRule.HARD_MAX) {
            return false;
        }
        for (int loop : loops(rules)) {
            if (loop >= 0) {
                return false;
            }
        }
        Map<Long, Integer> heights = new HashMap<>();
        for (LogicNode<K> node : graph.nodes()) {
            if (node.type().op() == Op.SUBRULE && height(graph, id(node.settings()), heights) > MAX_DEPTH) {
                return false;
            }
        }
        return true;
    }

    /**
     * How many sub-rules deep a node running {@code id} goes, itself counted; {@link Integer#MAX_VALUE} when it or a
     * sub-rule it runs is missing. Needs a graph without loops.
     */
    private static <K> int height(LogicGraph<K> graph, long id, Map<Long, Integer> heights) {
        Integer known = heights.get(id);
        if (known != null) {
            return known;
        }
        Optional<SubRule<K>> rule = graph.subRule(id);
        int height = Integer.MAX_VALUE;
        if (rule.isPresent()) {
            int inner = 0;
            for (LogicNode<K> node : rule.get().body().nodes()) {
                if (node.type().op() == Op.SUBRULE) {
                    inner = Math.max(inner, height(graph, id(node.settings()), heights));
                }
            }
            height = inner == Integer.MAX_VALUE ? inner : inner + 1;
        }
        heights.put(id, height);
        return height;
    }

    /** {@code graph} with the sub-rules its sub-rules run that it lacks taken from {@code library}. */
    private static <K> LogicGraph<K> withMissing(LogicGraph<K> graph, Map<Long, SubRule<K>> library) {
        List<SubRule<K>> rules = new ArrayList<>(graph.subRules());
        Set<Long> have = new HashSet<>();
        for (SubRule<K> rule : rules) {
            have.add(rule.id());
        }
        boolean added = false;
        for (int i = 0; i < rules.size() && rules.size() < SubRule.HARD_MAX; i++) {
            for (LogicNode<K> node : rules.get(i).body().nodes()) {
                long id = node.type().op() == Op.SUBRULE ? id(node.settings()) : 0;
                SubRule<K> known = library.get(id);
                if (id != 0 && known != null && have.add(id) && rules.size() < SubRule.HARD_MAX) {
                    rules.add(known);
                    added = true;
                }
            }
        }
        return added ? graph.withSubRules(rules) : graph;
    }

    /**
     * What {@link #reconcile} made.
     *
     * @param <K>
     *            what items are
     * @param graph
     *            the rule to save
     * @param changed
     *            the sub-rules to carry to the network's other rules (changed in this save, or newer than theirs)
     */
    public record Saved<K>(LogicGraph<K> graph, Map<Long, SubRule<K>> changed) {
        public Saved {
            changed = Map.copyOf(changed);
        }
    }

    /**
     * A rule coming in from outside the network (an import, a paste, a card, a template), set against the network's
     * sub-rules ({@code library}): a sub-rule whose id the library has with another body or name gets a fresh id from
     * {@code ids}, so adding a rule never changes a sub-rule other rules use. Unused sub-rules are dropped first.
     */
    public static <K> LogicGraph<K> adopt(LogicGraph<K> graph, Map<Long, SubRule<K>> library, LongSupplier ids) {
        LogicGraph<K> kept = pruned(graph);
        Map<Long, Long> renamed = new HashMap<>();
        Set<Long> taken = new HashSet<>(library.keySet());
        for (SubRule<K> rule : kept.subRules()) {
            taken.add(rule.id());
        }
        for (SubRule<K> rule : kept.subRules()) {
            SubRule<K> known = library.get(rule.id());
            if (known != null && !known.equals(rule)) {
                long id = ids.getAsLong();
                while (id == 0 || !taken.add(id)) {
                    id = ids.getAsLong();
                }
                renamed.put(rule.id(), id);
            }
        }
        if (renamed.isEmpty()) {
            return kept;
        }
        List<SubRule<K>> rules = new ArrayList<>(kept.subRules().size());
        for (SubRule<K> rule : kept.subRules()) {
            LogicGraph<K> body = rule.body();
            SubRule<K> moved = rule.withBody(new LogicGraph<>(renamedCalls(body.nodes(), renamed), body.wires(),
                    body.groups(), List.of(), body.layout()));
            rules.add(moved.withId(renamed.getOrDefault(rule.id(), rule.id())));
        }
        return refreshCalls(new LogicGraph<>(renamedCalls(kept.nodes(), renamed), kept.wires(), kept.groups(), rules,
                kept.layout()));
    }

    private static <K> List<LogicNode<K>> renamedCalls(List<LogicNode<K>> nodes, Map<Long, Long> renamed) {
        List<LogicNode<K>> out = new ArrayList<>(nodes.size());
        for (LogicNode<K> node : nodes) {
            Long to = node.type().op() == Op.SUBRULE ? renamed.get(id(node.settings())) : null;
            out.add(to == null ? node : node.withSettings(node.settings().withNumber(ID, to)));
        }
        return out;
    }

    /**
     * The problems inside sub-rule body {@code body} as the editor shows them while the sub-rule is open: the body
     * compiled with its input nodes standing in for whatever the sub-rule node gets, nested sub-rules from
     * {@code rules} inlined (their problems on their nodes). An input fed from an input node counts as wired, and
     * problems that only the rule using the sub-rule can have (an unwired sub-rule input) are left out. Allocates; for
     * the editor, not per run.
     */
    public static <K> List<GraphError> bodyErrors(LogicGraph<K> body, List<SubRule<K>> rules, int maxNodes) {
        Expanded<K> expanded = expand(body.withSubRules(rules), maxNodes);
        List<GraphError> errors = new ArrayList<>();
        for (GraphError error : expanded.errors()) {
            if (!error.key().equals(OUTSIDE)) {
                errors.add(error);
            }
        }
        if (errors.isEmpty()) {
            errors.addAll(outside(LogicCompiler.compileFlat(expanded.graph(), maxNodes).errors(), expanded.origin()));
        }
        Set<String> fedInside = new HashSet<>();
        for (Wire wire : body.wires()) {
            LogicNode<K> from = body.node(wire.from());
            if (from != null && from.type().op() == Op.SUBRULE_INPUT) {
                fedInside.add(wire.to() + "/" + wire.input());
            }
        }
        List<GraphError> out = new ArrayList<>(errors.size());
        for (GraphError error : errors) {
            if (!fedInside.contains(error.node() + "/" + error.port())) {
                out.add(error);
            }
        }
        return out;
    }

    /**
     * Adds the sub-rules of {@code graph} to {@code library} (by id), for the host's list of a network's sub-rules:
     * where two versions of one id differ, the one with the higher {@link SubRule#rev} stays, on a tie the one found
     * first (the host walks its controllers in a fixed order).
     */
    public static <K> void collect(LogicGraph<K> graph, Map<Long, SubRule<K>> library) {
        for (SubRule<K> rule : graph.subRules()) {
            SubRule<K> known = library.get(rule.id());
            if (known == null || rule.rev() > known.rev()) {
                library.put(rule.id(), rule);
            }
        }
    }
}
