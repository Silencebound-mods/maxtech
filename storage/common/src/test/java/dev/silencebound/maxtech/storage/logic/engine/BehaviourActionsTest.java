package dev.silencebound.maxtech.storage.logic.engine;

import dev.silencebound.maxtech.lib.logic.CompiledGraph;
import dev.silencebound.maxtech.lib.logic.HostedNode;
import dev.silencebound.maxtech.lib.logic.LogicEvaluator;
import dev.silencebound.maxtech.lib.logic.LogicLang;
import dev.silencebound.maxtech.lib.logic.NodeHints;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.RunTrace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.logic.LogicCategory;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicServices;
import dev.silencebound.maxtech.lib.api.logic.NodeAction;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Storage's actions run as behaviours (logic move D2): the engine keeps what a run asked for and hands it to the host
 * only after a run without error, in the order asked and interleaved with the core's own actions; a setting asked again
 * takes the later value, one-shot work asked again is done once.
 */
class BehaviourActionsTest {
    /** A node of another mod that fails when it runs. */
    private static final NodeType FAILS = register("testmod:fails", context -> {
        if (context.fired("in")) {
            throw new IllegalStateException("broken");
        }
    }, 0, LogicCategory.CHECK);

    /** Another mod's action node: asks for its action when "in" fires; it adds a line to the host's log. */
    private static final NodeType MARKS = register("testmod:marks", context -> {
        if (context.fired("in")) {
            context.act(new Mark("marked"));
        }
    }, 3, LogicCategory.ACT);

    /** Another mod's action: one line in the fake's log. */
    private record Mark(String line) implements NodeAction {
        @Override
        public void perform(LogicServices host) {
            host.service(FakeContext.class).ifPresent(fake -> fake.actions.add(line));
        }
    }

    private static NodeType register(String id, dev.silencebound.maxtech.lib.api.logic.NodeBehaviour behaviour,
            int points, LogicCategory category) {
        NodeTypes.init();
        StorageActions.init();
        if (LogicRegistry.node(id).isEmpty()) {
            LogicNodeType.Builder builder = LogicNodeType.builder("testmod", id).category(category).actionPoints(points)
                    .input("in", LogicPortType.EVENT).behaviour(behaviour);
            if (category != LogicCategory.ACT) {
                // Only actions have no outputs.
                builder.output("out", LogicPortType.EVENT);
            }
            LogicRegistry.register(builder.build());
        }
        return NodeTypes.byId(id).orElseThrow();
    }

    private static List<String> lines(LogicEvaluator<String> evaluator) {
        List<String> lines = new ArrayList<>();
        RunTrace trace = evaluator.trace();
        for (int i = 0; i < trace.size(); i++) {
            lines.add(trace.node(i) + " " + trace.reason(i));
        }
        return lines;
    }

    @Test
    void nothingARunAskedForIsDoneWhenANodeFails() {
        CompiledGraph<String> graph = new TestGraph().node(1, NodeTypes.GRAPH_START)
                .node(2, StorageActions.NOTIFY, s -> s.withText("text", "hello"))
                .node(3, StorageActions.SET_PRIORITY, s -> s.withText("label", "lamps").withNumber("priority", 4))
                .node(4, MARKS).node(5, NodeTypes.SET_SHARED_VARIABLE, s -> s.withText("name", "x")).node(6, FAILS)
                .wire(1, "started", 2, "do").wire(1, "started", 3, "do").wire(1, "started", 4, "in")
                .wire(1, "started", 5, "do").wire(1, "started", 6, "in").compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        evaluator.run(context, 0);
        assertEquals(6, evaluator.scriptFailedNode(), "the failing node paused the run");
        assertEquals(List.of(), context.take(), "no action of the failed run, Storage's, another mod's or the core's");
        assertEquals(0, evaluator.lastActions());
    }

    @Test
    void aSettingAskedAgainTakesTheLaterValueAndOneShotWorkIsDoneOnce() {
        CompiledGraph<String> graph = new TestGraph().node(1, NodeTypes.GRAPH_START)
                .node(2, StorageActions.SET_PRIORITY, s -> s.withText("label", "lamps").withNumber("priority", 1))
                .node(3, StorageActions.REQUEST_CRAFT, s -> s.withItem("item", "iron").withNumber("amount", 5))
                .node(4, StorageActions.SET_PRIORITY, s -> s.withText("label", "lamps").withNumber("priority", 2))
                .node(5, StorageActions.REQUEST_CRAFT, s -> s.withItem("item", "iron").withNumber("amount", 9))
                .node(6, StorageActions.SET_PRIORITY, s -> s.withText("label", "pumps").withNumber("priority", 3))
                .wire(1, "started", 2, "do").wire(1, "started", 3, "do").wire(1, "started", 4, "do")
                .wire(1, "started", 5, "do").wire(1, "started", 6, "do").compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        evaluator.run(context, 0);
        // The later priority for "lamps" in the first one's place; the second craft of iron is the same work.
        assertEquals(List.of("priority lamps 2", "craft iron 5", "priority pumps 3"), context.take());
        assertEquals(3, evaluator.lastActions());
        assertTrue(lines(evaluator).contains("5 " + LogicLang.WHY_ALREADY_DONE), lines(evaluator).toString());
        // Points: one set priority, one craft request and the other priority; not the repeats.
        assertEquals(1 + 4 + 1, evaluator.lastActionPoints());
    }

    @Test
    void behaviourAndCoreActionsKeepTheOrderTheRunAskedForThem() {
        CompiledGraph<String> graph = new TestGraph().node(1, NodeTypes.GRAPH_START)
                .node(2, NodeTypes.SET_SHARED_VARIABLE, s -> s.withText("name", "a").withNumber("value", 1))
                .node(3, StorageActions.NOTIFY, s -> s.withText("text", "middle"))
                .node(4, NodeTypes.RUN_RULE, s -> s.withText("rule", "other")).node(5, MARKS)
                .wire(1, "started", 2, "do").wire(1, "started", 3, "do").wire(1, "started", 4, "do")
                .wire(1, "started", 5, "in").compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        evaluator.run(context, 0);
        // The run asks in evaluation order (here the nodes' order); the actions follow it, whichever kind each is.
        for (int id = 2; id < 5; id++) {
            assertTrue(graph.position(id) < graph.position(id + 1), "nodes " + id + " and " + (id + 1));
        }
        assertEquals(List.of("variable a 1", "notify middle 3", "run other", "marked"), context.take());
    }

    /** A fake that also keeps every action object handed to it. */
    private static final class Keeping extends FakeContext {
        final List<NodeAction> performed = new ArrayList<>();

        @Override
        public void perform(NodeAction action, LogicServices services) {
            performed.add(action);
            super.perform(action, services);
        }
    }

    @Test
    void aNodeReusesItsActionAcrossRunsWithEachRunsValue() {
        // Iron's count above 0 crafts that many: once at 5, once at 9, with the count back at 0 between.
        CompiledGraph<String> graph = new TestGraph().node(1, StorageNodes.ITEM_COUNT, s -> s.withItem("item", "iron"))
                .node(2, NodeTypes.COMPARE, s -> s.withText("mode", "above").withNumber("threshold", 0))
                .node(3, StorageActions.REQUEST_CRAFT, s -> s.withItem("item", "iron")).wire(1, "count", 2, "value")
                .wire(2, "turned_yes", 3, "do").wire(1, "count", 3, "amount").compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        Keeping context = new Keeping();
        context.count("iron", 5);
        evaluator.run(context, 0);
        assertEquals(List.of("craft iron 5"), context.take());
        context.count("iron", 0);
        evaluator.changed(0);
        evaluator.run(context, 1);
        assertEquals(List.of(), context.take());
        context.count("iron", 9);
        evaluator.changed(0);
        evaluator.run(context, 2);
        assertEquals(List.of("craft iron 9"), context.take(), "the second run's amount, not the first's");
        assertEquals(2, context.performed.size());
        assertSame(context.performed.get(0), context.performed.get(1), "one action object for the node and item");
    }

    /** A setting per item, the item's own target: a later value for the same item replaces the earlier one. */
    private record SetFor(@Nullable Object item, long value) implements NodeAction {
        @Override
        public void perform(LogicServices host) {
            host.service(FakeContext.class).ifPresent(fake -> fake.actions.add("set " + item + " " + value));
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof SetFor that && Objects.equals(item, that.item);
        }
    }

    /**
     * A host's setting node that fits a For each branch (none of Storage's settings does): sets the item's value to its
     * "value" input.
     */
    private static final NodeType SETS_FOR = setsFor();

    private static NodeType setsFor() {
        NodeTypes.init();
        if (LogicRegistry.node("testmod:sets_for").isEmpty()) {
            NodeTypes.registerHosted(LogicNodeType.builder("testmod", "testmod:sets_for").category(LogicCategory.ACT)
                    .actionPoints(1).input("in", LogicPortType.EVENT).input("item", LogicPortType.ITEM)
                    .input("value", LogicPortType.NUMBER).behaviour(context -> {
                        if (context.fired("in")) {
                            context.act(new SetFor(((HostedNode) context).item("item"), context.number("value")));
                        }
                    }).build(), NodeHints.NONE.takingRuntimeItem().fittingBranches());
        }
        return NodeTypes.byId("testmod:sets_for").orElseThrow();
    }

    @Test
    void aSettingInAForEachPassIsKeptPerItem() {
        // For each ore: set its value to its count, then to its count plus one; each item is its own target, so the
        // later value replaces the earlier one per item, and the core's call keeps the item of each pass. Outside the
        // pass the core's shared variable is set twice: the later value replaces the first in its place.
        CompiledGraph<String> graph = new TestGraph().node(1, NodeTypes.GRAPH_START)
                .node(2, NodeTypes.FOR_EACH, s -> s.withText("source", "tag").withItem("tag", "#ores"))
                .node(3, StorageNodes.ITEM_COUNT).node(4, SETS_FOR)
                .node(5, NodeTypes.MATH, s -> s.withText("operation", "add").withNumber("b", 1)).node(6, SETS_FOR)
                .node(7, NodeTypes.RUN_RULE, s -> s.withText("rule", "keep").withText("item_param", "item"))
                .node(8, NodeTypes.SET_SHARED_VARIABLE, s -> s.withText("name", "ores").withNumber("value", 1))
                .node(9, NodeTypes.SET_SHARED_VARIABLE, s -> s.withText("name", "ores").withNumber("value", 2))
                .wire(1, "started", 2, "do").wire(2, "item", 3, "item").wire(2, "each", 4, "in")
                .wire(2, "item", 4, "item").wire(3, "count", 4, "value").wire(3, "count", 5, "a")
                .wire(2, "each", 6, "in").wire(2, "item", 6, "item").wire(5, "result", 6, "value")
                .wire(2, "each", 7, "do").wire(2, "item", 7, "item").wire(1, "started", 8, "do")
                .wire(2, "done", 9, "do").compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext().count("gold", 10).count("iron", 2_000).count("copper", 999);
        context.tags.put("#ores", List.of("gold", "iron", "copper"));
        evaluator.run(context, 0);
        List<String> actions = context.take();
        assertEquals(List.of("set gold 11", "set iron 2001", "set copper 1000"),
                actions.stream().filter(line -> line.startsWith("set ")).toList(), "the later setting per item");
        assertEquals(List.of("run keep item=gold =0", "run keep item=iron =0", "run keep item=copper =0"),
                actions.stream().filter(line -> line.startsWith("run ")).toList(), "a call per item");
        assertEquals(List.of("variable ores 2"), actions.stream().filter(line -> line.startsWith("variable ")).toList(),
                "the later variable value");
    }
}
