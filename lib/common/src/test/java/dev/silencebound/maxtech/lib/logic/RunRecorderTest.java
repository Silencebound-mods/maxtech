package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The editor's replay ring (canvas batch 3): bounded, oldest dropped, values and evaluated nodes per run. */
class RunRecorderTest {
    static {
        NodeTypes.init();
    }

    /** A shared variable into a band (on below 100, off above 300) whose turn-on counts in a counter. */
    private static CompiledGraph<CoreNodesTest.Key> graph() {
        return new CoreNodesTest.Graph().node(1, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "stock"))
                .node(2, CoreNodes.BAND,
                        s -> s.withNumber(CoreNodes.ON_BELOW, 100).withNumber(CoreNodes.OFF_ABOVE, 300))
                .node(3, NodeTypes.COUNTER, s -> s).wire(1, "value", 2, "value").wire(2, "turned_on", 3, "up")
                .compiled();
    }

    @Test
    void keepsOnlyTheNewestRunsUpToItsCapacity() {
        CompiledGraph<CoreNodesTest.Key> graph = graph();
        LogicEvaluator<CoreNodesTest.Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.trackEvaluated(true);
        CoreNodesTest.Host host = new CoreNodesTest.Host();
        RunRecorder recorder = new RunRecorder(3);
        int value = graph.slot(1, "value");
        for (int i = 0; i < 5; i++) {
            host.value = 10L * (i + 1);
            evaluator.changed(0);
            evaluator.run(host, 100 + i);
            recorder.record(evaluator, 100 + i, evaluator.lastCost());
        }
        assertEquals(3, recorder.size(), "bounded by its capacity");
        assertEquals(3, recorder.run(0), "the oldest kept is run 3");
        assertEquals(5, recorder.run(2), "the newest is run 5");
        assertEquals(-1, recorder.find(2), "run 2 was dropped");
        assertEquals(1, recorder.find(4));
        assertEquals(102, recorder.gameTime(0));
        assertEquals(30, recorder.value(0, value), "the value after run 3");
        assertEquals(50, recorder.value(2, value), "the value after run 5");
    }

    @Test
    void marksOnlyTheNodesARunEvaluated() {
        CompiledGraph<CoreNodesTest.Key> graph = graph();
        LogicEvaluator<CoreNodesTest.Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.trackEvaluated(true);
        CoreNodesTest.Host host = new CoreNodesTest.Host();
        RunRecorder recorder = new RunRecorder(10);
        host.value = 50;
        evaluator.run(host, 1);
        recorder.record(evaluator, 1, evaluator.lastCost());
        host.value = 200;
        evaluator.changed(0);
        evaluator.run(host, 2);
        recorder.record(evaluator, 2, evaluator.lastCost());
        int counter = graph.position(3);
        int band = graph.position(2);
        assertTrue(recorder.evaluated(0, counter), "the first run turned the band on and counted");
        assertTrue(recorder.evaluated(1, band), "the band ran again for the new value");
        assertFalse(recorder.evaluated(1, counter), "200 holds the band: nothing to count");
    }

    @Test
    void anEvaluatorNotTrackingMarksNothing() {
        CompiledGraph<CoreNodesTest.Key> graph = graph();
        LogicEvaluator<CoreNodesTest.Key> evaluator = new LogicEvaluator<>(graph);
        CoreNodesTest.Host host = new CoreNodesTest.Host();
        evaluator.run(host, 1);
        for (int pos = 0; pos < 3; pos++) {
            assertFalse(evaluator.evaluatedInLastRun(pos), "nothing kept while tracking is off");
        }
    }

    @Test
    void aNewEvaluatorStartsTheRingAfresh() {
        CoreNodesTest.Host host = new CoreNodesTest.Host();
        RunRecorder recorder = new RunRecorder(4);
        LogicEvaluator<CoreNodesTest.Key> first = new LogicEvaluator<>(graph());
        first.run(host, 1);
        recorder.record(first, 1, 0);
        LogicEvaluator<CoreNodesTest.Key> second = new LogicEvaluator<>(graph());
        second.run(host, 2);
        recorder.record(second, 2, 0);
        assertEquals(1, recorder.size(), "runs of the old version are gone");
        assertTrue(recorder.follows(second) && !recorder.follows(first), "it follows the new evaluator");
        assertEquals(2, recorder.gameTime(0));
    }
}
