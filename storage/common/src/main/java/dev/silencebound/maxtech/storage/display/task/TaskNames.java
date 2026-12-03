package dev.silencebound.maxtech.storage.display.task;

import dev.silencebound.maxtech.storage.logic.LogicCompiler;
import dev.silencebound.maxtech.storage.logic.NodeSettings;
import dev.silencebound.maxtech.storage.logic.NodeType;
import dev.silencebound.maxtech.storage.logic.NodeTypes;

/**
 * How a logic node names a task (M7C item 15): scope, board and task in one text, so a compiled watch or action holds
 * one string. Pure; any thread.
 */
public final class TaskNames {
    // The task nodes' setting names, as NodeTypes declares them.
    private static final String BOARD = "board";
    private static final String TASK = "task";
    private static final String BOARD_SCOPE = "board_scope";

    private TaskNames() {
    }

    /**
     * Makes the logic compiler name the task nodes' task this way ({@link LogicCompiler#registerText}). Called from
     * {@code ModContent#init()} during mod construction.
     */
    public static void registerLogicNodes() {
        LogicCompiler.registerText(NodeTypes.TASK_STATE.id(), TaskNames::nodeName);
        LogicCompiler.registerText(NodeTypes.SET_TASK.id(), TaskNames::nodeName);
    }

    /** One text for a board's task: {@code n} or {@code t} for the scope, the board and the task, one per line. */
    public static String logicName(boolean networkScope, String board, String task) {
        return (networkScope ? "n" : "t") + "\n" + Task.clean(board, TaskBoardData.MAX_BOARD_NAME) + "\n"
                + Task.clean(task, Task.MAX_NAME);
    }

    /** A logic name readable in logs: "board / task". */
    public static String describe(String logicName) {
        String[] parts = logicName.split("\n", 3);
        return parts.length == 3 ? parts[1] + " / " + parts[2] : logicName;
    }

    /** A task node's task as one text: its scope, board and task. */
    private static String nodeName(NodeType type, NodeSettings<?> settings) {
        int scope = type.setting(BOARD_SCOPE).map(spec -> spec.choiceIndex(settings.text(BOARD_SCOPE).orElse("")))
                .orElse(0);
        return logicName(scope == 1, settings.text(BOARD).orElse(""), settings.text(TASK).orElse(""));
    }
}
