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
}
