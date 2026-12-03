package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/**
 * Something a host can watch for a rule: a value it offers again when it changes (an item count, a machine's progress)
 * or an event it passes on when it happens (a crafting job finished). A node type names the kinds it reads with
 * {@link LogicNodeType.Builder#watch}; the host subscribes to each watch of a rule and wakes the rule when one changed,
 * so nodes never poll. A host that does not know a kind offers nothing for it: its value reads 0 and its event never
 * comes.
 * <p>
 * Implement it with an enum or constants, one instance per kind: hosts and the engine compare kinds by identity.
 * Register each with {@link LogicRegistry#register(LogicWatchKind)}. Immutable and safe on any thread.
 */
@ApiStatus.Experimental
public interface LogicWatchKind {
    /**
     * The kind's id, {@code namespace:path}. A host may save it in keys of what a rule last read (Storage's controller
     * does for kinds that are not enum constants, which it keys by the constant's name), so keep a released kind's id
     * and enum constant name.
     */
    String id();

    /**
     * Whether the kind is an event the host passes on (read through {@link NodeContext#signalled} and
     * {@link NodeContext#signalAmount}) rather than a value it offers (read through {@link NodeContext#watched}).
     */
    boolean signal();

    /**
     * Whether every run reads the value again, changed or not: it moves all the time (the time of day) but the host
     * offers only some of its changes. No by default.
     */
    default boolean volatileValue() {
        return false;
    }
}
