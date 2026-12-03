package dev.silencebound.maxtech.lib.api.logic;

import java.util.Optional;
import org.jetbrains.annotations.ApiStatus;

/**
 * The services the host running a rule offers its nodes, looked up by type. What a host offers is its own: Storage's
 * controller offers its network, a host without a network offers none of that. A node asks for what it needs and does
 * nothing (or reads 0) when the host lacks it, so it works in any host. Called on the server thread during a run;
 * implementations must not allocate per lookup.
 */
@ApiStatus.Experimental
public interface LogicServices {
    /** The host's service of type {@code type}, or empty when this host has none. */
    <T> Optional<T> service(Class<T> type);
}
