package dev.silencebound.maxtech.storage.display.task;

import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.lib.logic.CompiledGraph;
import dev.silencebound.maxtech.lib.logic.LogicCompiler;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import java.util.List;
import org.junit.jupiter.api.Test;

/** How task nodes name their board's task through the logic compiler's text hook (M7C item 15). */
class TaskNamesTest {
    @Test
    void aTaskNodeWatchesItsScopeBoardAndTask() {
        TaskNames.registerLogicNodes();
        LogicGraph<String> graph = new LogicGraph<>(
                List.of(new LogicNode<>(1, StorageNodes.TASK_STATE, 0, 0, NodeSettings.<String>empty()
                        .withText("board", " Base ").withText("task", "Furnaces").withText("board_scope", "network"))),
                List.of());
        CompiledGraph<String> compiled = LogicCompiler.compile(graph, 64).graph().orElseThrow();
        assertEquals(TaskNames.logicName(true, "Base", "Furnaces"), compiled.watches().getFirst().name());
        assertEquals("n\nBase\nFurnaces", compiled.watches().getFirst().name());
    }
}
