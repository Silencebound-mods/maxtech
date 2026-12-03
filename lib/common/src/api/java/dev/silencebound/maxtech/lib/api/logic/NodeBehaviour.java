package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/**
 * What a node type of another mod does when its node runs: reads its inputs and settings and sets its outputs through
 * the context, and asks for actions through {@link NodeContext#act}. MaxTech's built-in nodes have none; the engine
 * runs them itself.
 * <p>
 * Called on the server thread while a rule runs (a task on its host's scheduler during the level tick), at most once
 * per node per run, and only when an input changed or the rule rechecks everything. It must return quickly, allocate
 * nothing on the way, change nothing in the world itself (actions do that, after the run) and not keep the context.
 * Throwing pauses the rule with the message on the node; nothing the run did is carried out.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface NodeBehaviour {
    /** Runs the node once: reads through {@code context} and sets its outputs and memory there. */
    void evaluate(NodeContext context);
}
