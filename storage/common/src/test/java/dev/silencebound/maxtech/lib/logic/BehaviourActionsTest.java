package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.logic.LogicCategory;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicServices;
import dev.silencebound.maxtech.lib.api.logic.NodeAction;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import java.util.ArrayList;
import java.util.List;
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
}
