package dev.silencebound.maxtech.lib.logic.editor;

import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeGroup;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import dev.silencebound.maxtech.lib.logic.Wire;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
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

    private final List<LogicNode<K>> nodes = new ArrayList<>();
    private final List<Wire> wires = new ArrayList<>();
    private final List<NodeGroup> groups = new ArrayList<>();
    /** The rule's sub-rules, kept as loaded; the editor's sub-rule edits replace them whole. */
    private List<SubRule<K>> subRules = List.of();
    private int nextId = 1;
    private int nextGroupId = 1;

    public EditorGraph(LogicGraph<K> graph) {
        load(graph);
    }

    /** Replaces everything with {@code graph} (on open and undo). */
    public void load(LogicGraph<K> graph) {
        nodes.clear();
        wires.clear();
        nodes.addAll(graph.nodes());
        wires.addAll(graph.wires());
        groups.clear();
        groups.addAll(graph.groups());
        subRules = graph.subRules();
        for (NodeGroup group : groups) {
            nextGroupId = Math.max(nextGroupId, group.id() + 1);
        }
        int max = 0;
        for (LogicNode<K> node : nodes) {
            max = Math.max(max, node.id());
        }
        nextId = Math.max(nextId, max + 1);
    }

    /** The graph as it is now. */
    public LogicGraph<K> snapshot() {
        return SubRules.pruned(new LogicGraph<>(nodes, wires, groups, subRules));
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
        return wires.remove(wire);
    }

    /** Changes node {@code id}'s settings and drops its wires that no longer fit; false when nothing changed. */
    public boolean setSettings(int id, NodeSettings<K> settings) {
        int index = indexOf(id);
        if (index < 0 || nodes.get(index).settings().equals(settings)) {
            return false;
        }
        nodes.set(index, nodes.get(index).withSettings(settings));
        wires.removeIf(wire -> (wire.from() == id || wire.to() == id) && !fits(wire));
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
        }
        wires.add(wire);
        return Connect.MADE;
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
