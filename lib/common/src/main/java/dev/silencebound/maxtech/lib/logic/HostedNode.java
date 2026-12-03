package dev.silencebound.maxtech.lib.logic;

import org.jspecify.annotations.Nullable;

/**
 * What a node of the mod hosting the logic blocks (Storage) reads beyond Lib's logic api: every {@code NodeContext} the
 * engine hands a behaviour is one, so the host's behaviours cast to it. Other mods' nodes keep to the api. Valid only
 * during the behaviour's call; server thread; allocates nothing.
 */
public interface HostedNode {
    /**
     * The item that item input or setting {@code name} names as the graph holds it (the host's own key, not a
     * {@code NodeKey}): the item of a For each's pass, a call or a failed job when the node takes it while the rule
     * runs, else the wired constant's or the setting's; null when none.
     */
    @Nullable
    Object item(String name);

    /** Adds {@code checks} to the run's cost, for a read the node made through the host's services. */
    void charge(int checks);
}
