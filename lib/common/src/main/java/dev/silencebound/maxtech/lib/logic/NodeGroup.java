package dev.silencebound.maxtech.lib.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A titled frame around some nodes of a rule, for the people reading it: the editor draws the frame around its members
 * and moves them together. Groups have no effect on what a rule does and the compiler never sees them. A node is in at
 * most one group. Saved inside the graph (see {@link LogicGraph#codec}), so groups travel with a rule's exports and
 * shared texts. Immutable.
 *
 * @param id
 *            the group's id, unique within its graph and never reused during one edit
 * @param title
 *            the title shown on the frame, up to {@link #MAX_TITLE} characters
 * @param colour
 *            which colour of the editor's palette the frame uses (any number; the editor wraps it)
 * @param collapsed
 *            whether the frame shows only its title bar
 * @param members
 *            the ids of the nodes inside, in the order they were added
 */
public record NodeGroup(int id, String title, int colour, boolean collapsed, List<Integer> members) {
    /** The longest title kept. */
    public static final int MAX_TITLE = 24;
    /** Most groups the codec reads. */
    public static final int HARD_MAX = 128;
    public static final Codec<NodeGroup> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(Codec.INT.fieldOf("id").forGetter(NodeGroup::id),
                    Codec.string(0, MAX_TITLE).optionalFieldOf("title", "").forGetter(NodeGroup::title),
                    Codec.intRange(0, 255).optionalFieldOf("colour", 0).forGetter(NodeGroup::colour),
                    Codec.BOOL.optionalFieldOf("collapsed", false).forGetter(NodeGroup::collapsed),
                    Codec.INT.listOf(0, LogicGraph.HARD_MAX_NODES).fieldOf("nodes").forGetter(NodeGroup::members))
            .apply(instance, NodeGroup::new));

    public NodeGroup {
        title = title.length() > MAX_TITLE ? title.substring(0, MAX_TITLE) : title;
        members = List.copyOf(members);
    }

    public NodeGroup withTitle(String value) {
        return new NodeGroup(id, value, colour, collapsed, members);
    }

    public NodeGroup withColour(int value) {
        return new NodeGroup(id, title, value, collapsed, members);
    }

    public NodeGroup withCollapsed(boolean value) {
        return new NodeGroup(id, title, colour, value, members);
    }

    public NodeGroup withMembers(List<Integer> value) {
        return new NodeGroup(id, title, colour, collapsed, value);
    }

    /**
     * {@code groups} without members that are not among {@code nodes} and without groups left empty; a node named by
     * two groups stays in the first, and a group whose id an earlier group has is dropped. The same list when nothing
     * needs to change.
     */
    public static <K> List<NodeGroup> pruned(List<NodeGroup> groups, List<LogicNode<K>> nodes) {
        if (groups.isEmpty()) {
            return groups;
        }
        Set<Integer> ids = new HashSet<>();
        for (LogicNode<K> node : nodes) {
            ids.add(node.id());
        }
        Set<Integer> taken = new HashSet<>();
        Set<Integer> seenIds = new HashSet<>();
        List<NodeGroup> result = new ArrayList<>(groups.size());
        for (NodeGroup group : groups) {
            if (!seenIds.add(group.id())) {
                continue;
            }
            List<Integer> kept = new ArrayList<>(group.members().size());
            for (int member : group.members()) {
                if (ids.contains(member) && taken.add(member)) {
                    kept.add(member);
                }
            }
            if (!kept.isEmpty()) {
                result.add(kept.size() == group.members().size() ? group : group.withMembers(kept));
            }
        }
        return result.equals(groups) ? groups : result;
    }
}
