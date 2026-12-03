package dev.silencebound.maxtech.storage.logic.nodes;

/**
 * What the server allows Alert nodes: a read service the Logic Controller offers while a rule evaluates. A host without
 * it lets each node's own cooldown stand. Server thread.
 */
@FunctionalInterface
public interface AlertLimits {
    /** The shortest time between two alerts of one node, in seconds ({@code logic.alertMinCooldownSeconds}). */
    long minCooldownSeconds();
}
