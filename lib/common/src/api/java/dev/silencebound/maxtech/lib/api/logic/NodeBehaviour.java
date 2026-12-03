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
    /** What {@link #prepare} returns by default: nothing prepared. */
    Object NOTHING_PREPARED = new Object();

    /**
     * Works out once, when the rule is compiled, what the node needs from its settings on every run (a limit, a mode),
     * so the run reads it with {@link NodeContext#prepared()} instead of looking settings up by name; output indices
     * for {@link NodeContext}'s index-based methods come from {@link LogicNodeType#outputIndex} here.
     * <p>
     * Called once per node each time its rule is compiled (when it is loaded or changed), never per run; the result
     * serves every run until the next compile. It may run off the server thread (the editor compiles rules on the
     * client to check them), so it must be pure: read only {@code settings}, touch no world or shared state. Return an
     * immutable object. Throwing leaves the node with {@link #NOTHING_PREPARED}, which its runs then see from
     * {@link NodeContext#prepared()}. Nothing by default.
     */
    default Object prepare(NodeSettingsView settings) {
        return NOTHING_PREPARED;
    }

    /** Runs the node once: reads through {@code context} and sets its outputs and memory there. */
    void evaluate(NodeContext context);

    /**
     * Whether {@code value} as the new value of the node's watch {@code watch} can change anything when the node runs
     * next. The host asks before it wakes the rule and skips the run when every node reading the watch says no (a
     * crossing whose limit the value does not cross, say). Read only the node's settings, memory and
     * {@link NodeContext#isUsed} here; set nothing. Called on the server thread, often, so allocate nothing. Yes by
     * default.
     */
    default boolean matters(NodeContext context, int watch, long value) {
        return true;
    }
}
