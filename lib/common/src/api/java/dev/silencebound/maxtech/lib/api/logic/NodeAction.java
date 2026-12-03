package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/**
 * Something a node asks its host to do, through {@link NodeContext#act}. The behaviour only asks; the host decides: it
 * keeps the run's actions and carries them out after the run finished without error, at most once per equal action
 * (records compare by value, so make actions records), in the order asked, and only those its budget and the rule
 * owner's access allow. A host in a simulate mode records them without carrying them out. {@link #perform} runs on the
 * server thread and may change the world through the services the host offers.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface NodeAction {
    /**
     * Carries the action out with the host's services; does nothing (or as much as it can) when a service it needs is
     * missing. Throwing is reported by the host on the node and stops only this action.
     */
    void perform(LogicServices host);

    /**
     * Whether this action sets something to a value (a device on or off, a priority) rather than doing one-shot work (a
     * craft request): a later action of a run that {@link #sameTarget targets the same thing} then replaces this one,
     * so the last value asked wins; one-shot work asked twice is done once. No by default.
     */
    default boolean replaces() {
        return false;
    }

    /**
     * For an action that {@link #replaces()}: whether {@code other} sets the same thing (the same setting of the same
     * devices), so the later of the two wins. By default whether the two are equal.
     */
    default boolean sameTarget(NodeAction other) {
        return equals(other);
    }
}
