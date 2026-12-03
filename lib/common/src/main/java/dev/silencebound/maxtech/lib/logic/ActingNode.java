package dev.silencebound.maxtech.lib.logic;

import org.jspecify.annotations.Nullable;

/**
 * The node whose action the host carries out now, as an action of the mod hosting the logic blocks sees it: the
 * {@code LogicServices} the engine hands {@code NodeAction#perform} offer it as a service of this type. For an action
 * that keeps state in its node (whose turn a pool send serves next) and for a notice that names the run's item. Only
 * during {@code perform}; server thread; allocates nothing.
 */
public interface ActingNode {
    /** Memory slot {@code slot} of the acting node; 0 for a slot outside its memory. */
    long memory(int slot);

    /** Sets memory slot {@code slot} of the acting node; a slot outside its memory is ignored. */
    void setMemory(int slot, long value);

    /** The item a node passed on from a signal in the run (a failed job's missing item); null when none did. */
    @Nullable
    Object runItem();

    /** The lang key of the acting node's type, for the host's record of what ran; empty outside an action. */
    String nameKey();
}
