package dev.silencebound.maxtech.lib.logic.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeGroup;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Wire;
import dev.silencebound.maxtech.lib.logic.editor.NodeArrange.Box;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Align, distribute and tidy are deterministic and undoable; groups move their members and survive undo. */
class ArrangeTest {
    @BeforeAll
    static void init() {
        NodeTypes.init();
    }

    private static Map<Integer, int[]> positions(List<Box> boxes) {
        Map<Integer, int[]> map = new HashMap<>();
        for (Box box : boxes) {
            map.put(box.id(), new int[]{box.x(), box.y()});
        }
        return map;
    }

    private static int[] p(Map<Integer, int[]> map, int id) {
        return Objects.requireNonNull(map.get(id));
    }

    private static LogicNode<String> node(EditorGraph<String> graph, int id) {
        return Objects.requireNonNull(graph.node(id));
    }

    private static NodeGroup group(EditorGraph<String> graph, int id) {
        return Objects.requireNonNull(graph.group(id));
    }

    private static List<Box> chain() {
        return List.of(new Box(1, 300, 90, 70, 30), new Box(2, 8, 20, 70, 30), new Box(3, 150, 200, 70, 30),
                new Box(4, 40, 140, 70, 30));
    }

    private static final List<Wire> WIRES = List.of(new Wire(2, "result", 1, "value"), new Wire(2, "result", 3, "a"),
            new Wire(3, "result", 1, "b"));

    @Test
    void alignMovesToTheOuterEdge() {
        for (Box box : NodeArrange.alignLeft(chain())) {
            assertEquals(8, box.x());
        }
        for (Box box : NodeArrange.alignTop(chain())) {
            assertEquals(20, box.y());
        }
    }

    @Test
    void distributeLeavesEqualGapsAndTheOuterOnesInPlace() {
        List<Box> placed = new ArrayList<>(NodeArrange.distributeHorizontally(chain()));
        placed.sort((a, b) -> Integer.compare(a.x(), b.x()));
        assertEquals(8, placed.get(0).x());
        assertEquals(300, placed.get(3).x());
        int gap1 = placed.get(1).x() - (placed.get(0).x() + 70);
        int gap2 = placed.get(2).x() - (placed.get(1).x() + 70);
        assertTrue(Math.abs(gap1 - gap2) <= NodeLayout.SNAP, gap1 + " and " + gap2);
        assertEquals(chain().subList(0, 2), NodeArrange.distributeHorizontally(chain().subList(0, 2)),
                "two are left alone");
    }

    @Test
    void tidyPutsFeedersLeftOfWhatTheyFeed() {
        Map<Integer, int[]> tidy = positions(NodeArrange.tidy(chain(), WIRES));
        assertTrue(p(tidy, 2)[0] < p(tidy, 3)[0], "2 feeds 3");
        assertTrue(p(tidy, 3)[0] < p(tidy, 1)[0], "3 feeds 1");
        assertEquals(p(tidy, 2)[0], p(tidy, 4)[0], "a node with no wires sits in the first layer");
        assertEquals(8, p(tidy, 2)[0], "the layout starts at the old top left corner");
        assertEquals(20, Math.min(Math.min(p(tidy, 1)[1], p(tidy, 2)[1]), Math.min(p(tidy, 3)[1], p(tidy, 4)[1])));
    }

    @Test
    void tidyDoesNotDependOnTheOrderOfNodesOrWires() {
        Map<Integer, int[]> expected = positions(NodeArrange.tidy(chain(), WIRES));
        Random random = new Random(7);
        for (int i = 0; i < 25; i++) {
            List<Box> boxes = new ArrayList<>(chain());
            List<Wire> wires = new ArrayList<>(WIRES);
            Collections.shuffle(boxes, random);
            Collections.shuffle(wires, random);
            Map<Integer, int[]> got = positions(NodeArrange.tidy(boxes, wires));
            for (Box box : chain()) {
                assertEquals(List.of(p(expected, box.id())[0], p(expected, box.id())[1]),
                        List.of(p(got, box.id())[0], p(got, box.id())[1]), "node " + box.id());
            }
        }
        assertEquals(NodeArrange.tidy(chain(), WIRES), NodeArrange.tidy(chain(), WIRES));
    }

    @Test
    void tidyTerminatesOnACycle() {
        List<Wire> loop = List.of(new Wire(1, "result", 2, "value"), new Wire(2, "result", 3, "a"),
                new Wire(3, "result", 1, "value"));
        List<Box> tidy = NodeArrange.tidy(chain(), loop);
        assertEquals(4, tidy.size());
        Map<Integer, int[]> map = positions(tidy);
        assertFalse(p(map, 1)[0] == p(map, 2)[0] && p(map, 2)[0] == p(map, 3)[0], "the cycle was cut somewhere");
    }

    @Test
    void arrangingIsOneUndoableStep() {
        EditorGraph<String> graph = new EditorGraph<>(LogicGraph.empty());
        int a = graph.add(NodeTypes.NOT, 200, 100, NodeSettings.empty());
        int b = graph.add(NodeTypes.NOT, 20, 60, NodeSettings.empty());
        graph.connect(b, "result", a, "value");
        LogicGraph<String> before = graph.snapshot();
        assertTrue(graph.moveAll(new int[]{a, b}, new int[]{20, 20}, new int[]{60, 60}));
        assertFalse(before.equals(graph.snapshot()));
        graph.load(before);
        assertEquals(before, graph.snapshot());
        assertEquals(200, node(graph, a).x());
    }

    @Test
    void groupsMoveTheirMembersAndComeBackOnUndo() {
        EditorGraph<String> graph = new EditorGraph<>(LogicGraph.empty());
        int a = graph.add(NodeTypes.NOT, 0, 0, NodeSettings.empty());
        int b = graph.add(NodeTypes.NOT, 100, 0, NodeSettings.empty());
        int c = graph.add(NodeTypes.NOT, 200, 0, NodeSettings.empty());
        LogicGraph<String> before = graph.snapshot();
        int group = graph.addGroup(List.of(a, b), "Pair", 1);
        assertTrue(group > 0);
        assertEquals(group, graph.groupOf(a));
        assertEquals(-1, graph.groupOf(c));
        LogicGraph<String> grouped = graph.snapshot();
        assertTrue(graph.translate(group(graph, group).members(), 16, 8));
        assertEquals(16, node(graph, a).x());
        assertEquals(116, node(graph, b).x());
        assertEquals(200, node(graph, c).x(), "a node outside the group stays");
        graph.load(grouped);
        assertEquals(0, node(graph, a).x());
        assertEquals(List.of(new NodeGroup(group, "Pair", 1, false, List.of(a, b))), graph.groups());
        graph.load(before);
        assertEquals(List.of(), graph.groups(), "undoing the group removes it");
    }

    @Test
    void aNodeIsInOneGroupAndDeletingItsLastNodeDeletesTheGroup() {
        EditorGraph<String> graph = new EditorGraph<>(LogicGraph.empty());
        int a = graph.add(NodeTypes.NOT, 0, 0, NodeSettings.empty());
        int b = graph.add(NodeTypes.NOT, 100, 0, NodeSettings.empty());
        int first = graph.addGroup(List.of(a, b), "One", 0);
        int second = graph.addGroup(List.of(b), "Two", 0);
        assertEquals(second, graph.groupOf(b), "b moved to the new group");
        assertEquals(first, graph.groupOf(a));
        graph.remove(b);
        assertEquals(1, graph.groups().size(), "the group left empty is gone");
        assertTrue(graph.renameGroup(first, "Renamed"));
        assertFalse(graph.renameGroup(first, "Renamed"), "no change, no undo step");
        assertTrue(graph.collapseGroup(first, true));
        assertTrue(graph.recolourGroup(first, 3));
        assertTrue(graph.removeGroup(first));
        assertEquals(1, graph.size(), "ungrouping keeps the node");
    }
}
