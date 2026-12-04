package dev.silencebound.maxtech.lib.logic.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.logic.GraphError;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.PortType;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import dev.silencebound.maxtech.lib.logic.Wire;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The editor's side of sub-rules (canvas batch 2): making one from a selection, opening it and editing inside while the
 * snapshot stays the whole rule, telling which sub-rules changed, offering the network's sub-rules in the palette, and
 * the problems shown inside.
 */
class SubRuleEditingTest {
    @BeforeAll
    static void init() {
        NodeTypes.init();
    }

    private static LogicNode<String> node(int id, dev.silencebound.maxtech.lib.logic.NodeType type) {
        return new LogicNode<>(id, type, id * 40, 0, NodeSettings.empty());
    }

    /** A shared variable (1) into two nots in a row (2, 3), the last into a third not (4). */
    private static LogicGraph<String> chain() {
        LogicNode<String> source = new LogicNode<>(1, NodeTypes.SHARED_VARIABLE, 0, 0,
                NodeSettings.<String>empty().withText(NodeTypes.NAME, "on"));
        return new LogicGraph<>(List.of(source, node(2, NodeTypes.NOT), node(3, NodeTypes.NOT), node(4, NodeTypes.NOT)),
                List.of(new Wire(1, "yes", 2, "value"), new Wire(2, "result", 3, "value"),
                        new Wire(3, "result", 4, "value")));
    }

    @Test
    void editingInsideKeepsTheSnapshotTheWholeRule() {
        EditorGraph<String> graph = new EditorGraph<>(chain());
        assertEquals(List.of(), graph.makeSubRule(List.of(2, 3), 11, "Twice not"));
        LogicGraph<String> made = graph.snapshot();
        LogicNode<String> call = made.nodes().stream().filter(n -> n.type() == NodeTypes.SUBRULE).findFirst()
                .orElseThrow();
        assertTrue(LogicGraphCheck.compiles(made), "the rule with the sub-rule compiles");

        assertTrue(graph.enter(call.id()));
        assertEquals(List.of(11L), graph.path());
        assertEquals(made, graph.snapshot(), "entering changes nothing");
        int extra = graph.add(NodeTypes.SUBRULE_OUTPUT, 200, 80, SubRules.boundary("also", PortType.YES_NO));
        assertTrue(graph.connect(2, "result", extra, "value").made());
        LogicGraph<String> edited = graph.snapshot();
        assertEquals(3, edited.nodes().size(), "still the rule's own nodes: 1, 4 and the sub-rule node");
        LogicNode<String> refreshed = Objects.requireNonNull(edited.node(call.id()));
        List<Port> outputs = refreshed.type().outputs(refreshed.settings());
        assertEquals(2, outputs.size(), "the node outside got the new output");
        assertEquals(List.of(11L), graph.changedSubRules());

        assertTrue(graph.leave(0));
        assertTrue(graph.path().isEmpty());
        assertEquals(edited, graph.snapshot(), "leaving changes nothing either");
        assertEquals(3, graph.nodes().size(), "the rule's own nodes are shown again");
    }

    @Test
    void undoWhileInsideStaysInside() {
        EditorGraph<String> graph = new EditorGraph<>(chain());
        graph.makeSubRule(List.of(2, 3), 11, "Twice not");
        LogicGraph<String> before = graph.snapshot();
        int call = before.nodes().stream().filter(n -> n.type() == NodeTypes.SUBRULE).findFirst().orElseThrow().id();
        graph.enter(call);
        graph.add(NodeTypes.NOT, 0, 200, NodeSettings.empty());
        graph.load(before);
        assertEquals(List.of(11L), graph.path(), "the sub-rule is still there, so still open");
        assertEquals(before, graph.snapshot());
        assertEquals(List.of(11L), graph.changedSubRules(), "made in this edit, so new to the network");
    }

    @Test
    void undoingMakeSubRuleWhileInsideGoesBackOut() {
        EditorGraph<String> graph = new EditorGraph<>(chain());
        LogicGraph<String> before = graph.snapshot();
        graph.makeSubRule(List.of(2, 3), 11, "Twice not");
        LogicGraph<String> made = graph.snapshot();
        int call = made.nodes().stream().filter(n -> n.type() == NodeTypes.SUBRULE).findFirst().orElseThrow().id();
        assertTrue(graph.enter(call));
        graph.load(before);
        assertEquals(List.of(), graph.path(), "the sub-rule is gone, so the rule is shown");
        assertEquals(4, graph.nodes().size(), "with its own nodes");
        int added = graph.add(NodeTypes.NOT, 0, 200, NodeSettings.empty());
        assertTrue(graph.snapshot().node(added) != null, "an edit now lands in the rule, not in an orphan body");

        graph.load(made);
        assertTrue(graph.enter(call));
        graph.load(made.withSubRules(List.of()).withSubRules(made.subRules()));
        assertEquals(List.of(11L), graph.path(), "still run from outside: stays open");
    }

    @Test
    void aDraggedWireFindsTheSubRulesRealPorts() {
        EditorGraph<String> graph = new EditorGraph<>(chain());
        graph.makeSubRule(List.of(2, 3), 11, "Twice not");
        NodeSettings<String> call = SubRules.callSettings(graph.subRule(11).orElseThrow());
        assertEquals(java.util.Optional.empty(), Palette.joinPort(NodeTypes.SUBRULE, PortType.YES_NO, true),
                "the bare type has no ports");
        assertTrue(Palette.joinPort(NodeTypes.SUBRULE, call, PortType.YES_NO, true).isPresent(),
                "a yes/no wire goes into its input");
        assertTrue(Palette.joinPort(NodeTypes.SUBRULE, call, PortType.YES_NO, false).isPresent(),
                "and comes from its output");
        assertEquals(java.util.Optional.empty(), Palette.joinPort(NodeTypes.SUBRULE, call, PortType.NUMBER, true),
                "a number wire does not fit");
    }

    @Test
    void renameThenUndoLeavesTheSubRuleAsItWas() {
        SubRule<String> host = new SubRule<>(11, "Twice not",
                new LogicGraph<>(List.of(node(1, NodeTypes.CONSTANT)), List.of()), 4);
        LogicGraph<String> opened = new LogicGraph<>(
                List.of(new LogicNode<>(1, NodeTypes.SUBRULE, 0, 0, SubRules.callSettings(host))), List.of(), List.of(),
                List.of(host));
        EditorGraph<String> graph = new EditorGraph<>(opened);
        LogicGraph<String> before = graph.snapshot();
        assertTrue(graph.renameSubRule(11, "Double"));
        assertEquals(4, graph.subRule(11).orElseThrow().rev(), "a rename keeps the revision");
        assertEquals(List.of(11L), graph.changedSubRules());
        graph.load(before);
        assertEquals("Twice not", graph.subRule(11).orElseThrow().name());
        assertEquals("Twice not",
                Objects.requireNonNull(graph.snapshot().node(1)).settings().text(SubRules.NAME).orElseThrow(),
                "the node follows");
        assertEquals(List.of(), graph.changedSubRules(), "nothing changed any more");
    }

    @Test
    void theNetworksSubRulesAreOfferedButOnlyUsedOnesSaved() {
        SubRule<String> other = new SubRule<>(99, "Elsewhere",
                new LogicGraph<>(List.of(node(1, NodeTypes.CONSTANT)), List.of()));
        EditorGraph<String> graph = new EditorGraph<>(chain().withSubRules(List.of(other)));
        assertEquals(List.of(), graph.snapshot().subRules(), "not used, not saved");
        assertEquals(List.of(other), graph.subRules(), "but known");
        List<Palette.Row> rows = Palette.subRuleRows(false, graph.subRules(), graph.path());
        assertEquals(2, rows.size(), "a heading and the sub-rule");
        assertEquals(99L, rows.get(1).subRule());
        int placed = graph.addSubRule(99, 0, 0);
        assertTrue(placed > 0);
        assertEquals(List.of(other), graph.snapshot().subRules(), "used now");
        graph.load(chain());
        assertEquals(List.of(other), graph.subRules(), "an undo keeps it in the palette");

        graph.makeSubRule(List.of(2), 12, "One not");
        int call = graph.snapshot().nodes().stream().filter(n -> n.type() == NodeTypes.SUBRULE).findFirst()
                .orElseThrow().id();
        graph.enter(call);
        List<Palette.Row> inside = Palette.subRuleRows(true, graph.subRules(), graph.path());
        assertEquals(NodeTypes.SUBRULE_INPUT, inside.get(1).type().orElseThrow());
        assertFalse(inside.stream().anyMatch(row -> row.subRule() == 12), "a sub-rule does not offer itself");
        assertEquals(-1, graph.addSubRule(12, 0, 0));
    }

    @Test
    void problemsInsideAreTheBodysOwn() {
        EditorGraph<String> graph = new EditorGraph<>(chain());
        graph.makeSubRule(List.of(2, 3), 11, "Twice not");
        SubRule<String> rule = graph.subRule(11).orElseThrow();
        assertEquals(List.of(), SubRules.bodyErrors(rule.body(), List.of(), 64),
                "a node fed by an input counts as wired");
        LogicGraph<String> broken = new LogicGraph<>(rule.body().nodes(),
                rule.body().wires().stream().filter(wire -> !(wire.from() == 2 && wire.to() == 3)).toList());
        assertEquals(List.of(new GraphError(3, "value", PortType.YES_NO.connectKey(), "")),
                SubRules.bodyErrors(broken, List.of(), 64), "the second not lost its wire");
    }

    @Test
    void renamingFollowsToTheNodes() {
        EditorGraph<String> graph = new EditorGraph<>(chain());
        graph.makeSubRule(List.of(2, 3), 11, "Twice not");
        assertTrue(graph.renameSubRule(11, "Double"));
        LogicNode<String> call = graph.snapshot().nodes().stream().filter(n -> n.type() == NodeTypes.SUBRULE)
                .findFirst().orElseThrow();
        assertEquals("Double", call.settings().text(SubRules.NAME).orElseThrow());
        assertFalse(graph.renameSubRule(11, "  "), "an empty name is refused");
    }

    /** Compiles a graph with the core's limit. */
    private static final class LogicGraphCheck {
        static boolean compiles(LogicGraph<String> graph) {
            return dev.silencebound.maxtech.lib.logic.LogicCompiler.compile(graph, 64).errors().isEmpty();
        }
    }
}
