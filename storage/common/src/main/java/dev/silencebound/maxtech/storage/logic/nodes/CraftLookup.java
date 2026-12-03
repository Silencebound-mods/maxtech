package dev.silencebound.maxtech.storage.logic.nodes;

/**
 * The read-only view of crafting a logic node may ask the host for while the rule evaluates (request craft's "already
 * running" check). It changes nothing and is never the controller itself, so a node cannot act around
 * {@code NodeContext.act}. Server thread only.
 *
 * @param <K>
 *            what items are ({@code LogicKey} in game)
 */
@FunctionalInterface
public interface CraftLookup<K> {
    /** Whether a craft of {@code item} is out on the network {@code label} names (empty: the own network). */
    boolean craftRunning(K item, String label);
}
