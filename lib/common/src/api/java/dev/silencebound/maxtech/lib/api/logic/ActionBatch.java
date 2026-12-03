package dev.silencebound.maxtech.lib.api.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import org.jetbrains.annotations.ApiStatus;

/**
 * The actions one run asked for ({@link NodeContext#act}), for a host to keep during the run and carry out after it:
 * equal actions are kept once, in the order first asked. A host reuses one batch for every run; it allocates only while
 * growing past its largest run. Not thread-safe: one host's runs, on the server thread.
 */
@ApiStatus.Experimental
public final class ActionBatch {
    private final List<NodeAction> actions = new ArrayList<>();

    /** Keeps {@code action}; false when an equal one is kept already (it is kept once). */
    public boolean add(NodeAction action) {
        for (int i = 0; i < actions.size(); i++) {
            if (actions.get(i).equals(action)) {
                return false;
            }
        }
        actions.add(action);
        return true;
    }

    /** How many actions are kept. */
    public int size() {
        return actions.size();
    }

    /** The kept action at {@code index}, in the order asked; for a simulate mode's record. */
    public NodeAction get(int index) {
        return actions.get(index);
    }

    /**
     * Carries out every kept action in order with {@code host}'s services and empties the batch. An action that throws
     * is handed to {@code failed} and the rest still run.
     */
    public void performAll(LogicServices host, BiConsumer<NodeAction, RuntimeException> failed) {
        try {
            for (int i = 0; i < actions.size(); i++) {
                NodeAction action = actions.get(i);
                try {
                    action.perform(host);
                } catch (RuntimeException e) {
                    failed.accept(action, e);
                }
            }
        } finally {
            actions.clear();
        }
    }

    /** Drops every kept action: the run failed or was only simulated. */
    public void clear() {
        actions.clear();
    }
}
