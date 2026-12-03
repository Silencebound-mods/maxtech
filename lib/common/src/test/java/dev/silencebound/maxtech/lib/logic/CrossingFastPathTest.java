package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicSetting;
import dev.silencebound.maxtech.lib.api.logic.LogicWatch;
import dev.silencebound.maxtech.lib.api.logic.LogicWatchKind;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A crossing on a graph watch ({@link CrossingBehaviour}) is run and asked by the evaluator itself, without calls
 * through the node's context ({@link CompiledNode.Behaving#crossing}); its outputs, why lines and what matters are the
 * behaviour's.
 */
class CrossingFastPathTest {
    enum LoadWatch implements LogicWatchKind {
        LOAD;

        @Override
        public String id() {
            return "testmod:crossing_load";
        }

        @Override
        public boolean signal() {
            return false;
        }
    }

    private static final String ID = "testmod:crossing";
    private static final NodeType CROSSING = register();

    private static NodeType register() {
        NodeTypes.init();
        if (LogicRegistry.node(ID).isEmpty()) {
            LogicRegistry.register(LogicNodeType.builder("testmod", ID).output("crossed", LogicPortType.EVENT)
                    .output("past", LogicPortType.YES_NO).output("count", LogicPortType.NUMBER)
                    .setting(LogicSetting.choice("mode", List.of("above", "below"), "gui.testmod.logic.setting.mode"))
                    .setting(LogicSetting.number("threshold", -1000, 1000, 0, "gui.testmod.logic.setting.threshold"))
                    .setting(LogicSetting.number("switch_back", -1000, 1000, 0, "gui.testmod.logic.setting.back"))
                    .memory(1).watch(LogicWatch.of(LoadWatch.LOAD)).behaviour(new CrossingBehaviour(true)).build());
        }
        return NodeTypes.byId(ID).orElseThrow();
    }

    private static final String SLOW_ID = "testmod:crossing_slow";
    /**
     * The same crossing with a fourth output, which keeps it off the evaluator's own path: it runs through its context
     * ({@link CrossingBehaviour#evaluate}).
     */
    private static final NodeType SLOW = registerSlow();

    private static NodeType registerSlow() {
        NodeTypes.init();
        if (LogicRegistry.node(SLOW_ID).isEmpty()) {
            LogicRegistry.register(LogicNodeType.builder("testmod", SLOW_ID).output("crossed", LogicPortType.EVENT)
                    .output("past", LogicPortType.YES_NO).output("count", LogicPortType.NUMBER)
                    .output("spare", LogicPortType.NUMBER)
                    .setting(LogicSetting.choice("mode", List.of("above", "below"), "gui.testmod.logic.setting.mode"))
                    .setting(LogicSetting.number("threshold", -1000, 1000, 0, "gui.testmod.logic.setting.threshold"))
                    .setting(LogicSetting.number("switch_back", -1000, 1000, 0, "gui.testmod.logic.setting.back"))
                    .memory(1).watch(LogicWatch.of(LoadWatch.LOAD)).behaviour(new CrossingBehaviour(true)).build());
        }
        return NodeTypes.byId(SLOW_ID).orElseThrow();
    }

    /** Feeds {@code counts} one run each; per run the crossing's "past" and how often it fired so far. */
    private static long[][] feed(CompiledGraph<String> graph, long[] counts) {
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        long[][] seen = new long[counts.length][];
        for (int i = 0; i < counts.length; i++) {
            context.set(LoadWatch.LOAD, "", "", "", counts[i]);
            evaluator.changed(watch(graph));
            evaluator.run(context, i);
            seen[i] = new long[]{evaluator.value(graph.slot(1, "past")), evaluator.value(graph.slot(2, "count"))};
        }
        return seen;
    }

    private static void assertSeen(long[] past, long[] fired, long[][] seen, String what) {
        for (int i = 0; i < past.length; i++) {
            assertEquals(past[i], seen[i][0], what + ": past at run " + i);
            assertEquals(fired[i], seen[i][1], what + ": fired at run " + i);
        }
    }

    @Test
    void belowModeCrossesDownAndSwitchesBackAbove() {
        CompiledGraph<String> graph = new TestGraph()
                .node(1, CROSSING,
                        s -> s.withText("mode", "below").withNumber("threshold", 100).withNumber("switch_back", 120))
                .node(2, NodeTypes.COUNTER).wire(1, "crossed", 2, "up").compiled();
        CompiledNode.Behaving below = graph.nodes[0].behaving;
        assertTrue(below != null && below.crossing);
        long[] counts = {150, 90, 110, 121, 99};
        assertSeen(new long[]{0, 1, 1, 0, 1}, new long[]{0, 1, 1, 1, 2}, feed(graph, counts), "below");
    }

    @Test
    void anUnsetSwitchBackIsTheLimit() {
        CompiledGraph<String> graph = new TestGraph().node(1, CROSSING, s -> s.withNumber("threshold", 100))
                .node(2, NodeTypes.COUNTER).wire(1, "crossed", 2, "up").compiled();
        long[] counts = {101, 100, 101};
        assertSeen(new long[]{1, 0, 1}, new long[]{1, 1, 2}, feed(graph, counts), "no switch-back");
    }

    @Test
    void twoCrossingsOnOneWatchEachFireAndMatter() {
        CompiledGraph<String> graph = new TestGraph()
                .node(1, CROSSING, s -> s.withNumber("threshold", 100).withNumber("switch_back", 80))
                .node(2, NodeTypes.COUNTER).wire(1, "crossed", 2, "up")
                .node(3, CROSSING, s -> s.withNumber("threshold", 200).withNumber("switch_back", 150))
                .node(4, NodeTypes.COUNTER).wire(3, "crossed", 4, "up").compiled();
        assertEquals(1, graph.watches().size(), "one watch for both");
        int w = watch(graph);
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext().set(LoadWatch.LOAD, "", "", "", 50);
        evaluator.run(context, 0);
        assertEquals(false, evaluator.matters(w, 90), "crosses neither");
        assertTrue(evaluator.matters(w, 150), "crosses the first");
        context.set(LoadWatch.LOAD, "", "", "", 150);
        evaluator.changed(w);
        evaluator.run(context, 1);
        assertEquals(false, evaluator.matters(w, 190), "the first holds, the second not reached");
        assertTrue(evaluator.matters(w, 250), "crosses the second");
        context.set(LoadWatch.LOAD, "", "", "", 250);
        evaluator.changed(w);
        evaluator.run(context, 2);
        assertEquals(1, evaluator.value(graph.slot(2, "count")));
        assertEquals(1, evaluator.value(graph.slot(4, "count")));
        assertTrue(evaluator.matters(w, 120), "the second switches back");
    }

    @Test
    void theContextPathRunsLikeTheEvaluatorsOwn() {
        long[] counts = {50, 120, 90, 70, 130};
        long[][] own = feed(graph(true), counts);
        CompiledGraph<String> slow = new TestGraph()
                .node(1, SLOW, s -> s.withNumber("threshold", 100).withNumber("switch_back", 80))
                .node(2, NodeTypes.COUNTER).wire(1, "crossed", 2, "up")
                .node(3, NodeTypes.COMPARE, s -> s.withNumber("threshold", 10)).wire(1, "count", 3, "value").compiled();
        CompiledNode.Behaving slowNode = slow.nodes[0].behaving;
        assertTrue(slowNode != null && !slowNode.crossing, "the fourth output keeps it on the context path");
        long[][] context = feed(slow, counts);
        assertSeen(new long[]{0, 1, 1, 0, 1}, new long[]{0, 1, 1, 1, 2}, own, "own path, value read");
        for (int i = 0; i < counts.length; i++) {
            assertEquals(own[i][0], context[i][0], "past at run " + i);
            assertEquals(own[i][1], context[i][1], "fired at run " + i);
        }
    }

    private static CompiledGraph<String> graph(boolean readCount) {
        TestGraph graph = new TestGraph()
                .node(1, CROSSING, s -> s.withNumber("threshold", 100).withNumber("switch_back", 80))
                .node(2, NodeTypes.COUNTER).wire(1, "crossed", 2, "up");
        if (readCount) {
            graph.node(3, NodeTypes.COMPARE, s -> s.withNumber("threshold", 10)).wire(1, "count", 3, "value");
        }
        return graph.compiled();
    }

    private static int watch(CompiledGraph<String> graph) {
        return graph.watches().get(0).index();
    }

    @Test
    void aCrossingShowsItsStateCountAndWhy() {
        CompiledGraph<String> graph = graph(false);
        CompiledNode.Behaving crossing = graph.nodes[0].behaving;
        assertNotNull(crossing);
        assertTrue(crossing.crossing, "run without calls through the context");
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        long[] counts = {50, 60, 120, 90, 70};
        long[] past = {0, 0, 1, 1, 0};
        long[] fired = {0, 0, 1, 1, 1};
        long[] stillLimit = {-1, 100, -1, 80, -1};
        for (int i = 0; i < counts.length; i++) {
            context.set(LoadWatch.LOAD, "", "", "", counts[i]);
            evaluator.changed(watch(graph));
            evaluator.run(context, i);
            String at = "at count " + counts[i];
            assertEquals(counts[i], evaluator.value(graph.slot(1, "count")), at);
            assertEquals(past[i], evaluator.value(graph.slot(1, "past")), at);
            assertEquals(fired[i], evaluator.value(graph.slot(2, "count")), at);
            RunTrace trace = evaluator.trace();
            if (stillLimit[i] < 0) {
                assertEquals(-1, trace.find(1), at);
            } else {
                int line = trace.find(1);
                assertEquals(LogicLang.WHY_STILL, trace.reason(line), at);
                assertEquals(counts[i], trace.first(line), at);
                assertEquals(stillLimit[i], trace.second(line), at);
            }
        }
    }

    @Test
    void onlyChangesThatCrossMatterUnlessTheValueIsRead() {
        for (boolean readCount : new boolean[]{false, true}) {
            CompiledGraph<String> graph = graph(readCount);
            int w = watch(graph);
            LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
            FakeContext context = new FakeContext().set(LoadWatch.LOAD, "", "", "", 50);
            evaluator.run(context, 0);
            String read = readCount ? " (value read)" : "";
            assertEquals(readCount, evaluator.matters(w, 60), "below the limit" + read);
            assertTrue(evaluator.matters(w, 101), "crosses the limit" + read);
            context.set(LoadWatch.LOAD, "", "", "", 101);
            evaluator.changed(w);
            evaluator.run(context, 1);
            assertEquals(readCount, evaluator.matters(w, 90), "above the switch-back value" + read);
            assertTrue(evaluator.matters(w, 80), "switches back" + read);
        }
    }
}
