package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The task board nodes (M7C item 15): what a "task" node watches and reads, and what "set task" sends. */
class TaskNodesTest {
    /**
     * The host's text hook, as Storage's task boards register it during mod construction: scope, board and task, one
     * per line.
     */
    @BeforeEach
    void registerTaskNames() {
        LogicCompiler.registerText(NodeTypes.TASK_STATE.id(), TaskNodesTest::taskName);
        LogicCompiler.registerText(NodeTypes.SET_TASK.id(), TaskNodesTest::taskName);
    }

    private static String taskName(NodeType type, NodeSettings<?> settings) {
        String scope = "network".equals(settings.text("board_scope").orElse("")) ? "n" : "t";
        return scope + "\n" + settings.text("board").orElse("").strip() + "\n"
                + settings.text("task").orElse("").strip();
    }

    @Test
    void theHookNamesTheTaskAndATypeWithoutOneCompilesToNoText() {
        LogicCompiler.registerText(NodeTypes.TASK_STATE.id(), (type, settings) -> "hooked " + type.id());
        CompiledGraph<String> hooked = new TestGraph()
                .node(1, NodeTypes.TASK_STATE, s -> s.withText("board", "Base").withText("task", "Furnaces"))
                .compiled();
        assertEquals("hooked task_state", hooked.watches().getFirst().name(), "the registered hook makes the text");
        LogicCompiler.unregisterTextForTests(NodeTypes.TASK_STATE.id());
        CompiledGraph<String> bare = new TestGraph()
                .node(1, NodeTypes.TASK_STATE, s -> s.withText("board", "Base").withText("task", "Furnaces"))
                .compiled();
        assertEquals("", bare.watches().getFirst().name(), "no hook: an empty text");
    }

    @Test
    void aTaskNodeWatchesItsBoardAndTaskAndSplitsDoneFromProgress() {
        CompiledGraph<String> graph = new TestGraph().node(1, NodeTypes.TASK_STATE,
                s -> s.withText("board", " Base ").withText("task", "Furnaces").withText("board_scope", "network"))
                .compiled();
        assertEquals(1, graph.watches().size());
        Watch<String> watch = graph.watches().getFirst();
        assertEquals(WatchKind.TASK, watch.kind());
        assertEquals("n\nBase\nFurnaces", watch.name());
        FakeContext context = new FakeContext().set(WatchKind.TASK, "", "", watch.name(), (5L << 1) | 1);
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(context, 0);
        assertEquals(1, evaluator.value(graph.slot(1, "done")));
        assertEquals(5, evaluator.value(graph.slot(1, "progress")));
        context.set(WatchKind.TASK, "", "", watch.name(), 7L << 1);
        evaluator.changed(0);
        evaluator.run(context, 1);
        assertEquals(0, evaluator.value(graph.slot(1, "done")));
        assertEquals(7, evaluator.value(graph.slot(1, "progress")));
    }

    @Test
    void setTaskSendsOnItsEventAndDefaultsToDone() {
        FakeContext context = new FakeContext();
        CompiledGraph<String> graph = new TestGraph().node(1, NodeTypes.REDSTONE_CHANGES)
                .node(2, NodeTypes.SET_TASK, s -> s.withText("board", "Base").withText("task", "Furnaces"))
                .wire(1, "changed", 2, "do").compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(context, 0);
        assertEquals(List.of(), context.take(), "waits for its event");
        context.set(WatchKind.REDSTONE, "", "", "", 15);
        evaluator.changed(0);
        evaluator.run(context, 1);
        assertEquals(List.of("task t|Base|Furnaces true"), context.take(), "the team's board by default");
    }

    @Test
    void aTaskNodeNeedsATask() {
        CompileResult<String> result = new TestGraph().node(1, NodeTypes.TASK_STATE).compile();
        assertTrue(result.paused());
        assertTrue(result.errors().stream().anyMatch(error -> "task".equals(error.port())), result.errors()::toString);
    }
}
