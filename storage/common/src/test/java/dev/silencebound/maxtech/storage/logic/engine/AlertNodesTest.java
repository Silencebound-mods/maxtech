package dev.silencebound.maxtech.storage.logic.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.lib.logic.CompiledGraph;
import dev.silencebound.maxtech.lib.logic.CoreNodes;
import dev.silencebound.maxtech.lib.logic.LogicEvaluator;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.WatchKind;
import dev.silencebound.maxtech.storage.controller.alarm.AlarmKind;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import dev.silencebound.maxtech.storage.logic.nodes.StorageWatch;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The first node batch's Storage nodes: Item arrives or leaves, Alarm raised or cleared, Alert (its cooldown) and the
 * text inputs of Notify, Write to display and Alert.
 */
class AlertNodesTest {
    @Test
    void itemArrivesWhenTheFirstComesAndLeavesWithTheLast() {
        CompiledGraph<String> graph = new TestGraph()
                .node(1, StorageNodes.ITEM_ARRIVES, s -> s.withItem("item", "iron")).node(2, NodeTypes.COUNTER)
                .node(3, NodeTypes.COUNTER).wire(1, "arrived", 2, "up").wire(1, "gone", 3, "up").compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext().count("iron", 5);
        evaluator.run(context, 0);
        assertEquals(0, evaluator.value(graph.slot(2, "count")), "already there on the first look");
        assertEquals(1, evaluator.value(graph.slot(1, "present")));
        assertEquals(false, evaluator.matters(0, 7), "more of it changes nothing");
        assertEquals(true, evaluator.matters(0, 0), "the last one going matters");
        long[] counts = {0, 0, 3, 9, 0};
        long[] arrived = {0, 0, 1, 1, 1};
        long[] left = {1, 1, 1, 1, 2};
        for (int i = 0; i < counts.length; i++) {
            context.count("iron", counts[i]);
            evaluator.changed(0);
            evaluator.run(context, i + 1);
            assertEquals(arrived[i], evaluator.value(graph.slot(2, "count")), "arrived at " + counts[i]);
            assertEquals(left[i], evaluator.value(graph.slot(3, "count")), "left at " + counts[i]);
        }
        // A loaded graph remembers it was gone: the next one arriving fires, nothing fires for the load itself.
        LogicEvaluator<String> loaded = new LogicEvaluator<>(graph);
        loaded.load(evaluator.memory());
        loaded.run(context, 9);
        assertEquals(2, loaded.value(graph.slot(3, "count")), "no leave for the load");
        context.count("iron", 1);
        loaded.changed(0);
        loaded.run(context, 10);
        assertEquals(2, loaded.value(graph.slot(2, "count")), "arrived after the load");
    }

    @Test
    void alarmsFireRaisedAndCleared() {
        CompiledGraph<String> graph = new TestGraph()
                .node(1, StorageNodes.ALARM_CHANGES, s -> s.withText("alarm_kind", "low_power"))
                .node(2, NodeTypes.COUNTER).node(3, NodeTypes.COUNTER).wire(1, "raised", 2, "up")
                .wire(1, "cleared", 3, "up").compiled();
        assertEquals(AlarmKind.LOW_POWER.id() + 1, graph.watches().getFirst().number(), "low power's id + 1");
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext().set(StorageWatch.ALARMS, "", "", "", 1);
        evaluator.run(context, 0);
        assertEquals(0, evaluator.value(graph.slot(2, "count")), "first look");
        assertEquals(1, evaluator.value(graph.slot(1, "active")));
        long[] active = {2, 2, 0, 1};
        long[] raised = {1, 1, 1, 2};
        long[] cleared = {0, 0, 1, 1};
        for (int i = 0; i < active.length; i++) {
            context.set(StorageWatch.ALARMS, "", "", "", active[i]);
            evaluator.changed(0);
            evaluator.run(context, i + 1);
            assertEquals(raised[i], evaluator.value(graph.slot(2, "count")), "raised at " + active[i]);
            assertEquals(cleared[i], evaluator.value(graph.slot(3, "count")), "cleared at " + active[i]);
            assertEquals(active[i], evaluator.value(graph.slot(1, "alarms")));
        }
    }

    /** An alert fired by redstone every run: the context's redstone watch changes, so each run fires "when". */
    private static CompiledGraph<String> alertGraph(long cooldown) {
        return new TestGraph().node(1, NodeTypes.REDSTONE_CHANGES)
                .node(2, StorageActions.ALERT, s -> s.withText("text", "Lava low").withNumber("cooldown", cooldown))
                .wire(1, "changed", 2, "do").compiled();
    }

    @Test
    void anAlertWaitsOutItsCooldown() {
        CompiledGraph<String> graph = alertGraph(30);
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        evaluator.run(context, 0);
        // Redstone strength per run and the game time of the run: alerts first, not 10 s later, again after 30 s.
        long[] strength = {1, 2, 3, 4};
        long[] time = {10, 210, 609, 610};
        int[] alerts = {1, 0, 0, 1};
        for (int i = 0; i < strength.length; i++) {
            context.set(WatchKind.REDSTONE, "", "", "", strength[i]);
            evaluator.changed(0);
            evaluator.run(context, time[i]);
            List<String> done = context.take();
            assertEquals(alerts[i], done.size(), "at tick " + time[i] + ": " + done);
            if (alerts[i] == 1) {
                assertEquals("alert Lava low sound toast chat 32", done.getFirst());
            }
        }
    }

    @Test
    void theCooldownSurvivesSaveAndLoad() {
        CompiledGraph<String> graph = alertGraph(30);
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        evaluator.run(context, 0);
        context.set(WatchKind.REDSTONE, "", "", "", 1);
        evaluator.changed(0);
        evaluator.run(context, 10);
        assertEquals(1, context.take().size(), "alerted");
        LogicEvaluator<String> loaded = new LogicEvaluator<>(graph);
        loaded.load(evaluator.memory());
        context.set(WatchKind.REDSTONE, "", "", "", 2);
        loaded.changed(0);
        loaded.run(context, 100);
        assertEquals(0, context.take().size(), "still cooling down after the load");
        context.set(WatchKind.REDSTONE, "", "", "", 3);
        loaded.changed(0);
        loaded.run(context, 610);
        assertEquals(1, context.take().size(), "alerts again after the cooldown");
    }

    @Test
    void anEqualAlertDroppedFromTheRunSpendsNoCooldown() {
        CompiledGraph<String> graph = new TestGraph().node(1, NodeTypes.REDSTONE_CHANGES)
                .node(2, StorageActions.ALERT, s -> s.withText("text", "Lava low").withNumber("cooldown", 30))
                .node(3, StorageActions.ALERT, s -> s.withText("text", "Lava low").withNumber("cooldown", 30))
                .wire(1, "changed", 2, "do").wire(1, "changed", 3, "do").compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        evaluator.run(context, 0);
        context.set(WatchKind.REDSTONE, "", "", "", 1);
        evaluator.changed(0);
        evaluator.run(context, 10);
        assertEquals(1, context.take().size(), "one alert for two equal nodes");
        long spent = evaluator.memory().nodes().stream()
                .filter(e -> e.type().equals("alert") && e.values().getFirst() != 0).count();
        assertEquals(1, spent, "only the node whose alert was performed keeps a cooldown");
    }

    @Test
    void aClockSetBackDoesNotBlockTheAlert() {
        CompiledGraph<String> graph = alertGraph(30);
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        evaluator.run(context, 0);
        context.set(WatchKind.REDSTONE, "", "", "", 1);
        evaluator.changed(0);
        evaluator.run(context, 100000);
        assertEquals(1, context.take().size());
        context.set(WatchKind.REDSTONE, "", "", "", 2);
        evaluator.changed(0);
        evaluator.run(context, 50);
        assertEquals(1, context.take().size(), "game time went back: the last alert is long ago");
    }

    @Test
    void theServerMinimumOutlastsAShorterCooldown() {
        // The node asks for 1 s; the server's minimum (5 s in both presets) holds.
        CompiledGraph<String> graph = alertGraph(1);
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        FakeContext context = new FakeContext();
        evaluator.run(context, 0);
        long[] time = {10, 50, 109, 110};
        int[] alerts = {1, 0, 0, 1};
        for (int i = 0; i < time.length; i++) {
            context.set(WatchKind.REDSTONE, "", "", "", i + 1);
            evaluator.changed(0);
            evaluator.run(context, time[i]);
            assertEquals(alerts[i], context.take().size(), "at tick " + time[i]);
        }
    }

    @Test
    void textInputsReplaceTheMessages() {
        FakeContext context = new FakeContext().count("iron", 1234);
        CompiledGraph<String> graph = new TestGraph().node(1, StorageNodes.ITEM_COUNT, s -> s.withItem("item", "iron"))
                .node(2, CoreNodes.TEXT_FORMAT, s -> s.withText("template", "Iron {a:short}"))
                .node(3, NodeTypes.GRAPH_START).node(4, StorageActions.NOTIFY, s -> s.withText("text", "setting"))
                .node(5, StorageActions.WRITE_DISPLAY, s -> s.withText("label", "board").withText("text", "setting"))
                .node(6, StorageActions.ALERT, s -> s.withText("text", "setting")).wire(1, "count", 2, "a")
                .wire(2, "text", 4, "text").wire(2, "text", 5, "text").wire(2, "text", 6, "text")
                .wire(3, "started", 4, "do").wire(3, "started", 6, "do").compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(context, 0);
        assertEquals(
                List.of("notify Iron 1.2k " + (1 | 2), "display board Iron 1.2k",
                        "alert Iron 1.2k sound toast chat 32"),
                context.take().stream().sorted((a, b) -> order(a) - order(b)).toList());
    }

    private static int order(String action) {
        return action.startsWith("notify") ? 0 : action.startsWith("display") ? 1 : 2;
    }

    @Test
    void anUnwiredTextKeepsTheSetting() {
        FakeContext context = new FakeContext();
        CompiledGraph<String> graph = new TestGraph().node(1, NodeTypes.GRAPH_START)
                .node(2, StorageActions.NOTIFY, s -> s.withText("text", "From the setting")).wire(1, "started", 2, "do")
                .compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(context, 0);
        assertEquals(List.of("notify From the setting " + (1 | 2)), context.take());
    }
}
