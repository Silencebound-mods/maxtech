package dev.silencebound.maxtech.lib.logic.editor;

import dev.silencebound.maxtech.lib.logic.CanvasLayout;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeGroup;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Op;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import dev.silencebound.maxtech.lib.logic.Wire;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The graph a player is editing (M7L area F): nodes and wires that change in place, with {@link #snapshot()} giving the
 * immutable {@link LogicGraph} to save or keep for undo. Only valid wires can be made ({@link #connect}): an output to
 * an input of the same type on another node; a new wire into an input replaces the old one, since an input takes one
 * wire. Deleting a node deletes its wires; a settings change that alters a node's ports (a constant's kind) drops the
 * wires that no longer fit. Node ids are never reused within an edit, so saved memory stays with its node.
 *
 * <p>
 * Client thread only; not thread-safe.
 *
 * @param <K>
 *            what items are
 */
public final class EditorGraph<K> {
    /** What {@link #connect} did. */
    public enum Connect {
        /** The wire was made (replacing any wire that went into the input before). */
        MADE,
        /** The same wire is already there; nothing changed. */
        ALREADY,
        /** A node cannot feed itself directly. */
        SAME_NODE,
        /** The output and input carry different types. */
        WRONG_TYPE,
        /** A node or port named does not exist. */
        MISSING;

        public boolean made() {
            return this == MADE;
        }
    }

    /** The nodes, wires and groups of the level shown: the rule itself, or the sub-rule last entered. */
    private final List<LogicNode<K>> nodes = new ArrayList<>();
    private final List<Wire> wires = new ArrayList<>();
    private final List<NodeGroup> groups = new ArrayList<>();
    /** The level's sticky notes and bent wires (canvas batch 3). */
    private final List<CanvasLayout.Note> stickyNotes = new ArrayList<>();
    private final List<CanvasLayout.Reroute> reroutes = new ArrayList<>();
    /**
     * Every sub-rule the editor knows, by id: the rule's own and the network's others the host sent along (canvas batch
     * 2). The snapshot keeps only those the rule uses.
     */
    private final Map<Long, SubRule<K>> library = new LinkedHashMap<>();
    /** Each sub-rule as it was when the editor first saw it, to tell which ones this edit changed. */
    private final Map<Long, SubRule<K>> baseline = new HashMap<>();
    /** The sub-rules entered, outermost first; empty when the rule itself is shown. */
    private final List<Long> path = new ArrayList<>();
    /** While a sub-rule is shown: the rule's own nodes, wires and groups. */
    private LogicGraph<K> root = LogicGraph.empty();
    private int nextId = 1;
    private int nextGroupId = 1;
    private int nextNoteId = 1;

    public EditorGraph(LogicGraph<K> graph) {
        load(graph);
    }

    /**
     * Replaces everything with {@code graph} (on open and undo). Sub-rules the editor knew stay listed; a sub-rule
     * entered stays entered while {@code graph} still runs it from the level outside it, else the editor goes back out
     * to the last level that is still there (an undo of making the sub-rule shows the rule again).
     */
    public void load(LogicGraph<K> graph) {
        for (SubRule<K> rule : graph.subRules()) {
            if (!library.containsKey(rule.id())) {
                // First seen as the host sent it; one made in this edit stays new after an undo.
                baseline.put(rule.id(), rule);
            }
            library.put(rule.id(), rule);
        }
        root = graph.withSubRules(List.of());
        LogicGraph<K> outside = root;
        for (int i = 0; i < path.size(); i++) {
            long id = path.get(i);
            Optional<SubRule<K>> rule = graph.subRule(id);
            if (rule.isEmpty() || !runs(outside, id)) {
                path.subList(i, path.size()).clear();
                break;
            }
            outside = rule.get().body();
        }
        show(root);
    }

    /** Whether a node of {@code level} runs sub-rule {@code id}. */
    private static <K> boolean runs(LogicGraph<K> level, long id) {
        for (LogicNode<K> node : level.nodes()) {
            if (node.type().op() == Op.SUBRULE && SubRules.id(node.settings()) == id) {
                return true;
            }
        }
        return false;
    }

    /** Shows the level at the end of {@link #path}, with {@code rootLevel} as the rule's own level. */
    private void show(LogicGraph<K> rootLevel) {
        SubRule<K> entered = path.isEmpty() ? null : library.get(path.get(path.size() - 1));
        LogicGraph<K> level = entered == null ? rootLevel : entered.body();
        nodes.clear();
        wires.clear();
        groups.clear();
        nodes.addAll(level.nodes());
        wires.addAll(level.wires());
        groups.addAll(level.groups());
        stickyNotes.clear();
        reroutes.clear();
        stickyNotes.addAll(level.layout().notes());
        reroutes.addAll(level.layout().reroutes());
        for (CanvasLayout.Note note : stickyNotes) {
            nextNoteId = Math.max(nextNoteId, note.id() + 1);
        }
        for (NodeGroup group : groups) {
            nextGroupId = Math.max(nextGroupId, group.id() + 1);
        }
        int max = 0;
        for (LogicNode<K> node : nodes) {
            max = Math.max(max, node.id());
        }
        nextId = path.isEmpty() ? Math.max(nextId, max + 1) : max + 1;
    }

    /** The level shown, as a graph without sub-rules. */
    private LogicGraph<K> level() {
        return new LogicGraph<>(nodes, wires, groups, List.of(), new CanvasLayout(stickyNotes, reroutes).pruned(wires));
    }

    /**
     * The graph as it is now: the whole rule, with the sub-rule shown written back, sub-rule nodes following their
     * sub-rules' ports, and only the sub-rules it uses.
     */
    public LogicGraph<K> snapshot() {
        LogicGraph<K> top = path.isEmpty() ? level() : root;
        List<SubRule<K>> rules = new ArrayList<>(library.size());
        long shown = path.isEmpty() ? 0 : path.get(path.size() - 1);
        for (SubRule<K> rule : library.values()) {
            rules.add(rule.id() == shown ? rule.withBody(level()) : rule);
        }
        return SubRules.pruned(SubRules.refreshCalls(top.withSubRules(rules)));
    }

    // ---- sub-rules (canvas batch 2)

    /** The ids of the sub-rules entered, outermost first; empty when the rule itself is shown. */
    public List<Long> path() {
        return Collections.unmodifiableList(path);
    }

    /** The sub-rule with id {@code id} the editor knows. */
    public Optional<SubRule<K>> subRule(long id) {
        return Optional.ofNullable(library.get(id));
    }

    /** Every sub-rule the editor knows: the rule's and the network's, in the order they came. */
    public List<SubRule<K>> subRules() {
        return List.copyOf(library.values());
    }

    /** Writes the level shown back and makes the snapshot's sub-rules the library's (their nodes follow them). */
    private LogicGraph<K> settle() {
        LogicGraph<K> whole = snapshot();
        for (SubRule<K> rule : whole.subRules()) {
            library.put(rule.id(), rule);
        }
        root = whole.withSubRules(List.of());
        return whole;
    }

    /**
     * Shows the inside of the sub-rule node {@code node} of the level shown; false when it is no sub-rule node, its
     * sub-rule is unknown or already entered. Not an edit: the snapshot stays the same.
     */
    public boolean enter(int node) {
        LogicNode<K> call = node(node);
        long id = call == null || call.type().op() != Op.SUBRULE ? 0 : SubRules.id(call.settings());
        if (id == 0 || !library.containsKey(id) || path.contains(id)) {
            return false;
        }
        settle();
        path.add(id);
        show(root);
        return true;
    }

    /** Goes back out to {@code depth} levels entered (0: the rule itself); false when already there. */
    public boolean leave(int depth) {
        if (depth < 0 || depth >= path.size()) {
            return false;
        }
        settle();
        path.subList(depth, path.size()).clear();
        show(root);
        return true;
    }

    /**
     * Makes the nodes {@code ids} of the level shown into a sub-rule with id {@code id} called {@code name}
     * ({@link SubRules#extract}). Returns the refusal's lang key and arguments, or an empty list when it was made.
     */
    public List<String> makeSubRule(Collection<Integer> ids, long id, String name) {
        if (snapshot().subRules().size() >= SubRule.HARD_MAX) {
            return List.of(SubRules.TOO_MANY, Integer.toString(SubRule.HARD_MAX));
        }
        SubRules.Result<K> result = SubRules.extract(level(), ids, id, name);
        if (result.made().isEmpty()) {
            List<String> refusal = new ArrayList<>();
            refusal.add(result.refused());
            refusal.addAll(result.args());
            return refusal;
        }
        SubRules.Extracted<K> made = result.made().get();
        library.put(made.rule().id(), made.rule());
        nodes.clear();
        wires.clear();
        groups.clear();
        nodes.addAll(made.graph().nodes());
        wires.addAll(made.graph().wires());
        groups.addAll(made.graph().groups());
        nextId = Math.max(nextId, made.node() + 1);
        return List.of();
    }

    /**
     * Adds a node running known sub-rule {@code id} at ({@code x}, {@code y}); -1 when the sub-rule is unknown or
     * entered (a sub-rule cannot run itself).
     */
    public int addSubRule(long id, int x, int y) {
        SubRule<K> rule = library.get(id);
        if (rule == null || path.contains(id)) {
            return -1;
        }
        return add(NodeTypes.SUBRULE, x, y, SubRules.callSettings(rule));
    }

    /** Renames known sub-rule {@code id}; false when unknown, empty or unchanged. */
    public boolean renameSubRule(long id, String name) {
        SubRule<K> rule = library.get(id);
        String clean = SubRules.cleanName(name, SubRule.MAX_NAME);
        if (rule == null || clean.isEmpty() || clean.equals(rule.name())) {
            return false;
        }
        library.put(id, new SubRule<>(id, clean, rule.body(), rule.rev()));
        settle();
        show(root);
        return true;
    }

    /** The ids of the rule's sub-rules this edit made or changed, for the host's save. */
    public List<Long> changedSubRules() {
        List<Long> out = new ArrayList<>();
        for (SubRule<K> rule : snapshot().subRules()) {
            SubRule<K> before = baseline.get(rule.id());
            if (before == null || !before.equals(rule)) {
                out.add(rule.id());
            }
        }
        return out;
    }

    /** The nodes in drawing order (the last on top). */
    public List<LogicNode<K>> nodes() {
        return Collections.unmodifiableList(nodes);
    }

    /** The groups in drawing order (the last on top). */
    public List<NodeGroup> groups() {
        return Collections.unmodifiableList(groups);
    }

    public List<Wire> wires() {
        return Collections.unmodifiableList(wires);
    }

    public int size() {
        return nodes.size();
    }

    public @Nullable LogicNode<K> node(int id) {
        for (LogicNode<K> node : nodes) {
            if (node.id() == id) {
                return node;
            }
        }
        return null;
    }

    private int indexOf(int id) {
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).id() == id) {
                return i;
            }
        }
        return -1;
    }

    /** Adds a node of {@code type} at ({@code x}, {@code y}) and returns its id. */
    public int add(NodeType type, int x, int y, NodeSettings<K> settings) {
        int id = nextId++;
        nodes.add(new LogicNode<>(id, type, x, y, settings));
        return id;
    }

    /** Moves node {@code id}; false when it does not exist or is already there. */
    public boolean move(int id, int x, int y) {
        int index = indexOf(id);
        if (index < 0) {
            return false;
        }
        LogicNode<K> node = nodes.get(index);
        if (node.x() == x && node.y() == y) {
            return false;
        }
        nodes.set(index, new LogicNode<>(id, node.type(), x, y, node.settings()));
        return true;
    }

    /** Draws node {@code id} last, on top of the others. */
    public void raise(int id) {
        int index = indexOf(id);
        if (index >= 0 && index < nodes.size() - 1) {
            nodes.add(nodes.remove(index));
        }
    }

    /** Deletes node {@code id} and every wire to or from it; false when it does not exist. */
    public boolean remove(int id) {
        int index = indexOf(id);
        if (index < 0) {
            return false;
        }
        nodes.remove(index);
        wires.removeIf(wire -> wire.from() == id || wire.to() == id);
        dropFromGroups(Collections.singleton(id));
        dropLostReroutes();
        return true;
    }

    /** Takes {@code ids} out of every group and deletes the groups left empty. */
    private void dropFromGroups(Collection<Integer> ids) {
        for (int i = groups.size() - 1; i >= 0; i--) {
            NodeGroup group = groups.get(i);
            List<Integer> kept = new ArrayList<>(group.members());
            kept.removeAll(ids);
            if (kept.isEmpty()) {
                groups.remove(i);
            } else if (kept.size() != group.members().size()) {
                groups.set(i, group.withMembers(kept));
            }
        }
    }

    private int groupIndex(int id) {
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).id() == id) {
                return i;
            }
        }
        return -1;
    }

    public @Nullable NodeGroup group(int id) {
        int index = groupIndex(id);
        return index < 0 ? null : groups.get(index);
    }

    /** The id of the group node {@code node} is in, or -1. */
    public int groupOf(int node) {
        for (NodeGroup group : groups) {
            if (group.members().contains(node)) {
                return group.id();
            }
        }
        return -1;
    }

    /**
     * Frames the nodes {@code ids} (those that exist) as a new group called {@code title}; a node that was in another
     * group moves to the new one. Returns the group's id, or -1 when no node was named or the group limit is reached.
     */
    public int addGroup(Collection<Integer> ids, String title, int colour) {
        List<Integer> members = new ArrayList<>(ids.size());
        for (LogicNode<K> node : nodes) {
            if (ids.contains(node.id())) {
                members.add(node.id());
            }
        }
        if (members.isEmpty() || groups.size() >= NodeGroup.HARD_MAX) {
            return -1;
        }
        dropFromGroups(members);
        int id = nextGroupId++;
        groups.add(new NodeGroup(id, title, colour, false, members));
        return id;
    }

    /** Renames group {@code id}; false when it does not exist or already has that title. */
    public boolean renameGroup(int id, String title) {
        return replaceGroup(id, group -> group.withTitle(title));
    }

    public boolean recolourGroup(int id, int colour) {
        return replaceGroup(id, group -> group.withColour(colour));
    }

    public boolean collapseGroup(int id, boolean collapsed) {
        return replaceGroup(id, group -> group.withCollapsed(collapsed));
    }

    private boolean replaceGroup(int id, java.util.function.UnaryOperator<NodeGroup> change) {
        int index = groupIndex(id);
        if (index < 0) {
            return false;
        }
        NodeGroup changed = change.apply(groups.get(index));
        if (changed.equals(groups.get(index))) {
            return false;
        }
        groups.set(index, changed);
        return true;
    }

    /** Removes the frame of group {@code id}; its nodes stay. False when it does not exist. */
    public boolean removeGroup(int id) {
        int index = groupIndex(id);
        if (index < 0) {
            return false;
        }
        groups.remove(index);
        return true;
    }

    /** Moves the nodes {@code ids} by ({@code dx}, {@code dy}); false when nothing moved. */
    public boolean translate(Collection<Integer> ids, int dx, int dy) {
        if (dx == 0 && dy == 0) {
            return false;
        }
        boolean moved = false;
        for (int i = 0; i < nodes.size(); i++) {
            LogicNode<K> node = nodes.get(i);
            if (ids.contains(node.id())) {
                nodes.set(i, new LogicNode<>(node.id(), node.type(), node.x() + dx, node.y() + dy, node.settings()));
                moved = true;
            }
        }
        return moved;
    }

    /** Puts node {@code ids[i]} at ({@code xs[i]}, {@code ys[i]}); false when none changed. */
    public boolean moveAll(int[] ids, int[] xs, int[] ys) {
        boolean changed = false;
        for (int i = 0; i < ids.length; i++) {
            changed |= move(ids[i], xs[i], ys[i]);
        }
        return changed;
    }

    /** Deletes {@code wire}; false when it is not there. */
    public boolean remove(Wire wire) {
        boolean removed = wires.remove(wire);
        dropLostReroutes();
        return removed;
    }

    /** Changes node {@code id}'s settings and drops its wires that no longer fit; false when nothing changed. */
    public boolean setSettings(int id, NodeSettings<K> settings) {
        int index = indexOf(id);
        if (index < 0 || nodes.get(index).settings().equals(settings)) {
            return false;
        }
        nodes.set(index, nodes.get(index).withSettings(settings));
        wires.removeIf(wire -> (wire.from() == id || wire.to() == id) && !fits(wire));
        dropLostReroutes();
        return true;
    }

    private boolean fits(Wire wire) {
        LogicNode<K> from = node(wire.from());
        LogicNode<K> to = node(wire.to());
        if (from == null || to == null) {
            return false;
        }
        Optional<Port> out = output(from, wire.output());
        Optional<Port> in = input(to, wire.input());
        return out.isPresent() && in.isPresent() && out.get().type() == in.get().type();
    }

    /** The wire going into {@code node}'s input {@code input}, or null. */
    public @Nullable Wire wireInto(int node, String input) {
        for (Wire wire : wires) {
            if (wire.to() == node && wire.input().equals(input)) {
                return wire;
            }
        }
        return null;
    }

    /** Joins {@code from}'s output {@code output} to {@code to}'s input {@code input} if the types match. */
    public Connect connect(int from, String output, int to, String input) {
        LogicNode<K> source = node(from);
        LogicNode<K> target = node(to);
        if (source == null || target == null) {
            return Connect.MISSING;
        }
        if (from == to) {
            return Connect.SAME_NODE;
        }
        Optional<Port> out = output(source, output);
        Optional<Port> in = input(target, input);
        if (out.isEmpty() || in.isEmpty()) {
            return Connect.MISSING;
        }
        if (out.get().type() != in.get().type()) {
            return Connect.WRONG_TYPE;
        }
        Wire wire = new Wire(from, output, to, input);
        Wire old = wireInto(to, input);
        if (wire.equals(old)) {
            return Connect.ALREADY;
        }
        if (old != null) {
            wires.remove(old);
            dropLostReroutes();
        }
        wires.add(wire);
        return Connect.MADE;
    }

    // ---- sticky notes and reroute points (canvas batch 3)

    /** The sticky notes of the level shown, oldest first (drawn in that order). */
    public List<CanvasLayout.Note> stickyNotes() {
        return Collections.unmodifiableList(stickyNotes);
    }

    private int noteIndex(int id) {
        for (int i = 0; i < stickyNotes.size(); i++) {
            if (stickyNotes.get(i).id() == id) {
                return i;
            }
        }
        return -1;
    }

    public CanvasLayout.@Nullable Note stickyNote(int id) {
        int index = noteIndex(id);
        return index < 0 ? null : stickyNotes.get(index);
    }

    /**
     * Adds a sticky note saying {@code text} (cleaned, see {@link #cleanNoteText}) at ({@code x}, {@code y}); its id,
     * or -1 at {@link CanvasLayout#MAX_NOTES}.
     */
    public int addNote(int x, int y, String text) {
        if (stickyNotes.size() >= CanvasLayout.MAX_NOTES) {
            return -1;
        }
        int id = nextNoteId++;
        stickyNotes.add(new CanvasLayout.Note(id, x, y, cleanNoteText(text)));
        return id;
    }

    /** Moves note {@code id} to ({@code x}, {@code y}); false when it is not there or already there. */
    public boolean moveNote(int id, int x, int y) {
        int index = noteIndex(id);
        if (index < 0 || (stickyNotes.get(index).x() == x && stickyNotes.get(index).y() == y)) {
            return false;
        }
        stickyNotes.set(index, stickyNotes.get(index).at(x, y));
        return true;
    }

    /** Sets note {@code id}'s text (cleaned); false when it is not there or says that already. */
    public boolean setNoteText(int id, String text) {
        int index = noteIndex(id);
        String clean = cleanNoteText(text);
        if (index < 0 || stickyNotes.get(index).text().equals(clean)) {
            return false;
        }
        stickyNotes.set(index, stickyNotes.get(index).withText(clean));
        return true;
    }

    /** Deletes note {@code id}; false when it is not there. */
    public boolean removeNote(int id) {
        int index = noteIndex(id);
        if (index < 0) {
            return false;
        }
        stickyNotes.remove(index);
        return true;
    }

    /**
     * {@code text} as a note may hold it: control characters and formatting codes become spaces, cut to
     * {@link CanvasLayout#MAX_TEXT} characters without splitting a surrogate pair.
     */
    public static String cleanNoteText(String text) {
        StringBuilder out = new StringBuilder(Math.min(text.length(), CanvasLayout.MAX_TEXT));
        for (int i = 0; i < text.length();) {
            int c = text.codePointAt(i);
            int size = Character.charCount(c);
            if (out.length() + size > CanvasLayout.MAX_TEXT) {
                break;
            }
            if (c < ' ' || c == '\u007f' || c == '\u00a7') {
                out.append(' ');
            } else {
                out.appendCodePoint(c);
            }
            i += size;
        }
        return out.toString();
    }

    /** The reroute points of {@code wire} as {@code x, y} pairs; empty when it runs straight. */
    public List<Integer> points(Wire wire) {
        int index = rerouteIndex(wire);
        return index < 0 ? List.of() : reroutes.get(index).points();
    }

    private int rerouteIndex(Wire wire) {
        for (int i = 0; i < reroutes.size(); i++) {
            if (reroutes.get(i).wire().equals(wire)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Puts a reroute point at ({@code x}, {@code y}) as point {@code at} of {@code wire} (0 is nearest its output);
     * false when the wire is not there or has {@link CanvasLayout#MAX_POINTS} points already.
     */
    public boolean addPoint(Wire wire, int at, int x, int y) {
        if (!wires.contains(wire)) {
            return false;
        }
        List<Integer> points = new ArrayList<>(points(wire));
        if (points.size() / 2 >= CanvasLayout.MAX_POINTS) {
            return false;
        }
        int index = Math.clamp(at, 0, points.size() / 2) * 2;
        points.add(index, y);
        points.add(index, x);
        setPoints(wire, points);
        return true;
    }

    /**
     * Moves point {@code at} of {@code wire} to ({@code x}, {@code y}); false when there is no such point or no move.
     */
    public boolean movePoint(Wire wire, int at, int x, int y) {
        List<Integer> points = new ArrayList<>(points(wire));
        if (at < 0 || at * 2 >= points.size() || (points.get(at * 2) == x && points.get(at * 2 + 1) == y)) {
            return false;
        }
        points.set(at * 2, x);
        points.set(at * 2 + 1, y);
        setPoints(wire, points);
        return true;
    }

    /** Deletes point {@code at} of {@code wire}; false when there is no such point. */
    public boolean removePoint(Wire wire, int at) {
        List<Integer> points = new ArrayList<>(points(wire));
        if (at < 0 || at * 2 >= points.size()) {
            return false;
        }
        points.subList(at * 2, at * 2 + 2).clear();
        setPoints(wire, points);
        return true;
    }

    private void setPoints(Wire wire, List<Integer> points) {
        int index = rerouteIndex(wire);
        if (points.isEmpty()) {
            if (index >= 0) {
                reroutes.remove(index);
            }
        } else if (index < 0) {
            reroutes.add(new CanvasLayout.Reroute(wire, points));
        } else {
            reroutes.set(index, new CanvasLayout.Reroute(wire, points));
        }
    }

    /** Forgets the reroute points of wires that are gone. */
    private void dropLostReroutes() {
        if (!reroutes.isEmpty()) {
            reroutes.removeIf(reroute -> !wires.contains(reroute.wire()));
        }
    }

    /** {@code node}'s output called {@code name}, as its settings make it (a constant's output follows its kind). */
    public static Optional<Port> output(LogicNode<?> node, String name) {
        for (Port port : node.type().outputs(node.settings())) {
            if (port.name().equals(name)) {
                return Optional.of(port);
            }
        }
        return Optional.empty();
    }

    /** {@code node}'s input called {@code name}. */
    public static Optional<Port> input(LogicNode<?> node, String name) {
        for (Port port : node.type().inputs(node.settings())) {
            if (port.name().equals(name)) {
                return Optional.of(port);
            }
        }
        return Optional.empty();
    }
}
